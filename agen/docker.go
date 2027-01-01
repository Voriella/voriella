package main

import (
	"bufio"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"
	"unsafe"
)

// Docker dari paket Ubuntu, tanpa systemd: agen memegang docker.sock dan baru menyalakan dockerd saat ada yang memakainya,
// atau saat Ubuntu menyala bila ada container yang minta selalu hidup.

const (
	soketDocker = "/run/docker.sock"
	aturDocker  = "/etc/docker/daemon.json"
	logDocker   = "/var/log/dockerd.log"
)

var docker struct {
	sync.Mutex
	pid   int           // 0 bila tidak berjalan
	usai  chan struct{} // ditutup saat dockerd berakhir
	tutup bool          // Ubuntu sedang dimatikan
}

func adaDocker() bool {
	_, err := os.Stat("/usr/bin/dockerd")
	return err == nil
}

func jagaDocker() {
	for !adaDocker() {
		time.Sleep(2 * time.Second)
	}
	_ = os.Remove(soketDocker)
	l, err := net.ListenUnix("unix", &net.UnixAddr{Name: soketDocker, Net: "unix"})
	if err != nil {
		fmt.Println("agen: docker:", err)
		return
	}
	gid := 0
	if g, err := grup("docker"); err == nil {
		gid = g
	}
	_ = os.Chown(soketDocker, 0, gid)
	_ = os.Chmod(soketDocker, 0o660)
	f, err := l.File()
	if err != nil {
		fmt.Println("agen: docker:", err)
		return
	}
	for awal := selaluHidup(); ; awal = false {
		if !awal {
			tungguTamu(int(f.Fd()))
		}
		mulai := time.Now()
		if err := jalankanDocker(f); err != nil {
			fmt.Println("agen: docker:", err)
		}
		docker.Lock()
		tutup := docker.tutup
		docker.Unlock()
		if tutup {
			return
		}
		if time.Since(mulai) < 15*time.Second { // tidak mau menyala: yang menunggu diberi tahu, bukan diulang terus
			_ = l.SetDeadline(time.Now().Add(100 * time.Millisecond))
			for {
				c, err := l.Accept()
				if err != nil {
					break
				}
				_, _ = c.Write([]byte("HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n" +
					`{"message":"Docker tidak mau menyala. Sebabnya ada di ` + logDocker + `"}`))
				c.Close()
			}
			_ = l.SetDeadline(time.Time{})
		}
	}
}

func grup(nama string) (int, error) {
	isi, err := os.ReadFile("/etc/group")
	if err != nil {
		return 0, err
	}
	for _, b := range strings.Split(string(isi), "\n") {
		if f := strings.Split(b, ":"); len(f) >= 3 && f[0] == nama {
			return strconv.Atoi(f[2])
		}
	}
	return 0, os.ErrNotExist
}

func tungguTamu(fd int) {
	for {
		p := struct {
			fd             int32
			events, revent int16
		}{int32(fd), 1, 0} // POLLIN
		n, _, _ := syscall.Syscall6(syscall.SYS_PPOLL, uintptr(unsafe.Pointer(&p)), 1, 0, 0, 0, 0)
		if n == 1 {
			return
		}
	}
}

// selaluHidup: ada container dengan --restart always atau unless-stopped yang tidak sengaja dihentikan.
func selaluHidup() bool {
	semua, _ := filepath.Glob("/var/lib/docker/containers/*/hostconfig.json")
	for _, nama := range semua {
		var h struct{ RestartPolicy struct{ Name string } }
		var c struct{ HasBeenManuallyStopped bool }
		isi, _ := os.ReadFile(nama)
		_ = json.Unmarshal(isi, &h)
		isi, _ = os.ReadFile(filepath.Join(filepath.Dir(nama), "config.v2.json"))
		_ = json.Unmarshal(isi, &c)
		if h.RestartPolicy.Name == "always" || (h.RestartPolicy.Name == "unless-stopped" && !c.HasBeenManuallyStopped) {
			return true
		}
	}
	return false
}

func jalankanDocker(soket *os.File) error {
	if _, err := os.Stat(aturDocker); os.IsNotExist(err) {
		_ = os.MkdirAll(filepath.Dir(aturDocker), 0o755)
		// Yang bisa dipakai di gVisor; selebihnya boleh diubah pengguna.
		_ = os.WriteFile(aturDocker, []byte("{\n  \"storage-driver\": \"overlay2\",\n  \"ip6tables\": false,\n  \"shutdown-timeout\": 5\n}\n"), 0o644)
	}
	_ = os.WriteFile("/proc/sys/net/ipv4/ip_forward", []byte("1"), 0o644)
	for _, n := range []string{"iptables", "ip6tables"} { // gVisor tidak mengenal nftables
		if t, err := os.Readlink("/etc/alternatives/" + n); err == nil && !strings.HasSuffix(t, "-legacy") {
			jalan("/usr/bin/update-alternatives", "--set", n, "/usr/sbin/"+n+"-legacy")
		}
	}
	for _, sisa := range []string{"/run/docker.pid", "/run/docker/containerd/containerd.pid"} {
		_ = os.Remove(sisa)
	}
	catatan, err := os.Create(logDocker)
	if err != nil {
		return err
	}
	defer catatan.Close()
	nol, err := os.Open("/dev/null")
	if err != nil {
		return err
	}
	defer nol.Close()
	env := []string{"PATH=" + bakuPath, "HOME=/root", "LANG=C.UTF-8", "GOMAXPROCS=2", "LISTEN_FDS=1"}
	docker.Lock()
	if docker.tutup {
		docker.Unlock()
		return nil
	}
	selesai := make(chan syscall.WaitStatus, 1)
	kunci.Lock()
	// fd 3 = soketnya, seperti dari systemd; LISTEN_PID harus nomor dockerd sendiri.
	pid, err := syscall.ForkExec("/bin/sh", []string{"sh", "-c", "LISTEN_PID=$$ exec /usr/bin/dockerd -H fd://"}, &syscall.ProcAttr{Dir: "/", Env: env,
		Files: []uintptr{nol.Fd(), catatan.Fd(), catatan.Fd(), soket.Fd()}, Sys: &syscall.SysProcAttr{Setsid: true}})
	if err == nil {
		tunggu[pid] = selesai
	}
	kunci.Unlock()
	if err != nil {
		docker.Unlock()
		return err
	}
	usai := make(chan struct{})
	docker.pid, docker.usai = pid, usai
	docker.Unlock()
	s := <-selesai
	docker.Lock()
	docker.pid = 0
	docker.Unlock()
	close(usai)
	fmt.Println("agen: dockerd berakhir:", s.ExitStatus())
	return nil
}

// jalan menunggu satu program. os/exec memanen anaknya sendiri, yang berebut dengan panen().
func jalan(jalur string, arg ...string) {
	selesai := make(chan syscall.WaitStatus, 1)
	kunci.Lock()
	pid, err := syscall.ForkExec(jalur, append([]string{jalur}, arg...), &syscall.ProcAttr{Dir: "/", Env: []string{"PATH=" + bakuPath}})
	if err == nil {
		tunggu[pid] = selesai
	}
	kunci.Unlock()
	if err == nil {
		<-selesai
	}
}

// matikanDocker memberi container kesempatan menutup berkasnya.
func matikanDocker() {
	docker.Lock()
	docker.tutup = true
	pid, usai := docker.pid, docker.usai
	docker.Unlock()
	if pid == 0 {
		return
	}
	_ = syscall.Kill(pid, syscall.SIGTERM)
	select {
	case <-usai:
	case <-time.After(9 * time.Second):
	}
}

// sambungDocker menyambungkan program Windows langsung ke docker.sock, tanpa menjalankan program di Ubuntu untuk tiap sambungan.
func sambungDocker(c net.Conn, r *bufio.Reader) {
	var d net.Conn
	var err error
	for i := 0; i < 50; i++ { // Ubuntu mungkin baru saja menyala
		if d, err = net.Dial("unix", soketDocker); err == nil {
			break
		}
		time.Sleep(100 * time.Millisecond)
	}
	if err != nil {
		_, _ = c.Write([]byte("HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n" +
			`{"message":"Docker belum terpasang di Ubuntu."}`))
		return
	}
	defer d.Close()
	go func() {
		_, _ = io.Copy(d, r)
		_ = d.(*net.UnixConn).CloseWrite()
	}()
	_, _ = io.Copy(c, d)
	_ = c.(*net.TCPConn).CloseWrite()
}
