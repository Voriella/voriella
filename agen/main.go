// agen: proses utama Ubuntu di ruang Voriella. Aplikasinya tersambung ke sini dan meminta program dijalankan.
//
// Sambungan dibuka dengan u32 panjang + kolom yang dipisah NUL: token, perintah, tty, kolom, baris, pengguna, folder, cara, argumen...
// "cara+N": N kolom pertama sesudahnya adalah variabel NAMA=isi dari WSLENV.
// Sesudah itu bingkai: 1 bait jenis, u32 panjang, isi (little endian).
// Selain "jalan" ada "keadaan" (JSON, lihat keadaan.go), "docker" + apa + id container, dan "mati".
// Sesudah "soket" sambungannya menjadi docker.sock itu sendiri, tanpa bingkai.
// Dari wsl.exe: 0 masukan, 1 masukan habis, 2 ukuran (u16 kolom, u16 baris). Ke wsl.exe: 1 keluaran, 2 keluaran galat, 3 selesai (u32 kode), 4 pesan.
package main

import (
	"bufio"
	"crypto/subtle"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"os"
	"os/signal"
	"slices"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
	"unsafe"
)

const bakuPath = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/usr/games:/usr/local/games"

var (
	kunci  sync.Mutex
	tunggu = map[int]chan syscall.WaitStatus{}
)

func main() {
	if len(os.Args) == 4 && os.Args[1] == "bongkar" {
		if err := bongkar(os.Args[2], os.Args[3]); err != nil {
			fmt.Println(err)
			os.Exit(1)
		}
		return
	}
	port, token := os.Getenv("LINUX_PORT"), os.Getenv("LINUX_TOKEN")
	os.Unsetenv("LINUX_TOKEN")
	if port == "" || token == "" {
		fmt.Println("agen: hanya untuk dijalankan di ruangnya")
		os.Exit(2)
	}
	syscall.Umask(0o022)
	_ = os.Chmod("/", 0o755) // dibuat aplikasi sebagai 0700, padahal pengguna lain juga harus bisa lewat
	anak := make(chan os.Signal, 64)
	signal.Notify(anak, syscall.SIGCHLD)
	signal.Ignore(syscall.SIGHUP, syscall.SIGPIPE)
	go func() {
		for range anak {
			panen()
		}
	}()
	l, err := net.Listen("tcp4", ":"+port)
	if err != nil {
		fmt.Println("agen:", err)
		os.Exit(1)
	}
	if err := umumkan(port); err != nil {
		fmt.Println("agen: gerbang:", err)
		os.Exit(1)
	}
	fmt.Println("agen: siap")
	go awasiPort(port)
	go jagaDocker()
	for {
		c, err := l.Accept()
		if err != nil {
			time.Sleep(100 * time.Millisecond)
			continue
		}
		go layani(c, token)
	}
}

// pendengar membaca port yang didengarkan. Nilainya benar bila hanya lewat alamat lokal, yang tidak terjangkau dari luar Ubuntu.
func pendengar(sendiri map[int]*penerus) map[int]bool {
	ada := map[int]bool{}
	for _, nama := range []string{"/proc/net/tcp", "/proc/net/tcp6"} {
		isi, _ := os.ReadFile(nama)
		for _, b := range strings.Split(string(isi), "\n") {
			f := strings.Fields(b)
			if len(f) < 4 || f[3] != "0A" {
				continue
			}
			alamat, hex, _ := strings.Cut(f[1], ":")
			p64, err := strconv.ParseUint(hex, 16, 16)
			p := int(p64)
			if err != nil || p < 1024 || (sendiri[p] != nil && alamat == ipKami) {
				continue
			}
			lokal := (len(alamat) == 8 && strings.HasSuffix(alamat, "7F")) || alamat == "00000000000000000000000001000000" ||
				(strings.HasPrefix(alamat, "0000000000000000FFFF0000") && strings.HasSuffix(alamat, "7F"))
			if lama, sudah := ada[p]; !sudah || lama {
				ada[p] = lokal
			}
		}
	}
	return ada
}

const ipKami = "0F02000A" // 10.0.2.15

// penerus menerima di 10.0.2.15 untuk program yang hanya mendengarkan di 127.0.0.1 atau ::1.
type penerus struct{ l net.Listener }

func teruskan(p int) *penerus {
	l, err := net.Listen("tcp4", fmt.Sprintf("10.0.2.15:%d", p))
	if err != nil {
		return nil
	}
	go func() {
		for {
			a, err := l.Accept()
			if err != nil {
				return
			}
			go func() {
				defer a.Close()
				b, err := net.DialTimeout("tcp4", fmt.Sprintf("127.0.0.1:%d", p), 5*time.Second)
				if err != nil {
					if b, err = net.DialTimeout("tcp6", fmt.Sprintf("[::1]:%d", p), 5*time.Second); err != nil {
						return
					}
				}
				defer b.Close()
				usai := make(chan struct{})
				go func() {
					_, _ = io.Copy(b, a)
					_ = b.(*net.TCPConn).CloseWrite()
					close(usai)
				}()
				_, _ = io.Copy(a, b)
				_ = a.(*net.TCPConn).CloseWrite()
				<-usai
			}()
		}
	}()
	return &penerus{l}
}

// awasiPort membuat server di Ubuntu terjangkau dari Windows sebagai localhost, seperti di WSL.
func awasiPort(agen string) {
	sendiri := map[int]*penerus{}
	lama := agen
	for range time.Tick(2 * time.Second) {
		ada := pendengar(sendiri)
		for p, t := range sendiri {
			if !ada[p] {
				t.l.Close()
				delete(sendiri, p)
			}
		}
		daftar := []int{}
		for p, lokal := range ada {
			if lokal && sendiri[p] == nil {
				if t := teruskan(p); t != nil {
					sendiri[p] = t
				}
			}
			if strconv.Itoa(p) != agen {
				daftar = append(daftar, p)
			}
		}
		sort.Ints(daftar)
		baru := agen
		for _, p := range daftar[:min(len(daftar), 500)] { // jaring membaca paling banyak 4096 huruf
			baru += " " + strconv.Itoa(p)
		}
		if baru != lama && umumkan(baru) == nil {
			lama = baru
		}
	}
}

// umumkan meminta jaring membuka port-port ini di 127.0.0.1 HP, dan menutup yang tidak disebut.
func umumkan(port string) (err error) {
	for i := 0; i < 50; i++ {
		var c net.Conn
		if c, err = net.DialTimeout("tcp4", "10.0.2.2:1", 2*time.Second); err == nil {
			_, err = c.Write([]byte(port + "\n"))
			c.Close()
			return err
		}
		time.Sleep(100 * time.Millisecond)
	}
	return err
}

func panen() {
	for {
		var s syscall.WaitStatus
		pid, err := syscall.Wait4(-1, &s, syscall.WNOHANG, nil)
		if err == syscall.EINTR {
			continue
		}
		if err != nil || pid <= 0 {
			return
		}
		kunci.Lock()
		if c := tunggu[pid]; c != nil {
			c <- s
			delete(tunggu, pid)
		}
		kunci.Unlock()
	}
}

type penulis struct {
	sync.Mutex
	c net.Conn
}

func (p *penulis) kirim(jenis byte, isi []byte) error {
	b := make([]byte, 5+len(isi))
	b[0] = jenis
	binary.LittleEndian.PutUint32(b[1:], uint32(len(isi)))
	copy(b[5:], isi)
	p.Lock()
	defer p.Unlock()
	_, err := p.c.Write(b)
	return err
}

func (p *penulis) selesai(kode int) {
	var b [4]byte
	binary.LittleEndian.PutUint32(b[:], uint32(kode))
	_ = p.kirim(3, b[:])
}

func layani(c net.Conn, token string) {
	defer c.Close()
	r := bufio.NewReaderSize(c, 64<<10)
	_ = c.SetReadDeadline(time.Now().Add(10 * time.Second))
	var n uint32
	if binary.Read(r, binary.LittleEndian, &n) != nil || n > 1<<20 {
		return
	}
	b := make([]byte, n)
	if _, err := io.ReadFull(r, b); err != nil {
		return
	}
	k := strings.Split(string(b), "\x00")
	if subtle.ConstantTimeCompare([]byte(k[0]), []byte(token)) != 1 || len(k) < 2 {
		return
	}
	_ = c.SetReadDeadline(time.Time{})
	p := &penulis{c: c}
	switch {
	case k[1] == "mati":
		matikan()
		p.selesai(0)
		c.Close()
		os.Exit(0)
	case k[1] == "keadaan":
		_ = p.kirim(1, laporkan())
		p.selesai(0)
	case k[1] == "docker" && len(k) == 4:
		if err := aturWadah(k[2], k[3]); err != nil {
			_ = p.kirim(4, []byte(err.Error()))
			p.selesai(1)
			return
		}
		p.selesai(0)
	case k[1] == "soket":
		sambungDocker(c, r)
	case k[1] == "jalan" && len(k) >= 8:
		if err := jalankan(p, r, k[2] == "1", angka(k[3]), angka(k[4]), k[5], k[6], k[7], k[8:]); err != nil {
			_ = p.kirim(4, []byte(err.Error()))
			p.selesai(127)
		}
	}
}

func angka(s string) uint16 {
	n, _ := strconv.ParseUint(s, 10, 16)
	return uint16(n)
}

func matikan() {
	signal.Ignore(syscall.SIGTERM)
	matikanDocker()
	_ = syscall.Kill(-1, syscall.SIGHUP)
	_ = syscall.Kill(-1, syscall.SIGTERM)
	for i := 0; i < 20; i++ {
		time.Sleep(100 * time.Millisecond)
		if syscall.Kill(-1, 0) == syscall.ESRCH {
			break
		}
	}
	_ = syscall.Kill(-1, syscall.SIGKILL)
	syscall.Sync()
}

type orang struct {
	nama, rumah, shell string
	uid, gid           uint32
	grup               []uint32
}

func cari(nama string) (o orang, err error) {
	isi, err := os.ReadFile("/etc/passwd")
	if err != nil {
		return o, err
	}
	for _, b := range strings.Split(string(isi), "\n") {
		f := strings.Split(b, ":")
		if len(f) < 7 || f[0] != nama {
			continue
		}
		u, _ := strconv.ParseUint(f[2], 10, 32)
		g, _ := strconv.ParseUint(f[3], 10, 32)
		o = orang{nama: nama, rumah: f[5], shell: f[6], uid: uint32(u), gid: uint32(g)}
		if o.shell == "" {
			o.shell = "/bin/sh"
		}
		grup, _ := os.ReadFile("/etc/group")
		for _, b := range strings.Split(string(grup), "\n") {
			if f := strings.Split(b, ":"); len(f) >= 4 {
				for _, a := range strings.Split(f[3], ",") {
					if a == nama {
						n, _ := strconv.ParseUint(f[2], 10, 32)
						o.grup = append(o.grup, uint32(n))
					}
				}
			}
		}
		return o, nil
	}
	return o, fmt.Errorf("Pengguna %s tidak ada di Ubuntu.", nama)
}

func folder(minta, rumah string) (string, error) {
	if ada, boleh := strings.CutPrefix(minta, "?"); boleh { // folder Windows yang sedang dibuka, bila ada di sini
		if s, err := os.Stat(ada); err == nil && s.IsDir() {
			return ada, nil
		}
		minta = "~"
	}
	switch {
	case minta == "" || minta == "~":
		if s, err := os.Stat(rumah); err != nil || !s.IsDir() {
			return "/", nil
		}
		return rumah, nil
	case strings.HasPrefix(minta, "~/"):
		minta = rumah + minta[1:]
	}
	if s, err := os.Stat(minta); err != nil || !s.IsDir() {
		return "", fmt.Errorf("Folder %s tidak ada di Ubuntu.", minta)
	}
	return minta, nil
}

func program(nama, dir string) (string, error) {
	calon := []string{nama}
	if !strings.Contains(nama, "/") {
		calon = nil
		for _, d := range strings.Split(bakuPath, ":") {
			calon = append(calon, d+"/"+nama)
		}
	} else if nama[0] != '/' {
		calon[0] = dir + "/" + nama
	}
	for _, c := range calon {
		if s, err := os.Stat(c); err == nil && !s.IsDir() && s.Mode()&0o111 != 0 {
			return c, nil
		}
	}
	return "", fmt.Errorf("%s: perintah tidak ditemukan", nama)
}

func ioctl(f *os.File, minta uintptr, p unsafe.Pointer) error {
	if _, _, e := syscall.Syscall(syscall.SYS_IOCTL, f.Fd(), minta, uintptr(p)); e != 0 {
		return e
	}
	return nil
}

func ukuran(f *os.File, kolom, baris uint16) {
	if kolom > 0 && baris > 0 {
		w := [4]uint16{baris, kolom, 0, 0}
		_ = ioctl(f, syscall.TIOCSWINSZ, unsafe.Pointer(&w))
	}
}

func buatPty(kolom, baris uint16) (m, s *os.File, err error) {
	if m, err = os.OpenFile("/dev/ptmx", os.O_RDWR|syscall.O_NOCTTY, 0); err != nil {
		return nil, nil, err
	}
	var buka, nomor int32
	if err = ioctl(m, syscall.TIOCSPTLCK, unsafe.Pointer(&buka)); err == nil {
		err = ioctl(m, syscall.TIOCGPTN, unsafe.Pointer(&nomor))
	}
	if err == nil {
		s, err = os.OpenFile(fmt.Sprintf("/dev/pts/%d", nomor), os.O_RDWR|syscall.O_NOCTTY, 0)
	}
	if err != nil {
		m.Close()
		return nil, nil, err
	}
	ukuran(m, kolom, baris)
	return m, s, nil
}

func jalankan(p *penulis, r *bufio.Reader, tty bool, kolom, baris uint16, nama, minta, cara string, arg []string) error {
	var titipan []string
	if c, n, ada := strings.Cut(cara, "+"); ada {
		b := int(angka(n))
		if b > len(arg) {
			return errors.New("Permintaan tidak dikenal.")
		}
		cara, titipan, arg = c, arg[:b], arg[b:]
	}
	if nama == "" {
		nama = "root"
	}
	o, err := cari(nama)
	if err != nil {
		return err
	}
	dir, err := folder(minta, o.rumah)
	if err != nil {
		return err
	}
	jalur := o.shell
	switch cara {
	case "shell":
		arg = []string{"-" + o.shell[strings.LastIndexByte(o.shell, '/')+1:]}
	case "baris":
		arg = append([]string{o.shell, "-c"}, strings.Join(arg, " "))
	case "langsung":
		if len(arg) == 0 {
			return errors.New("Program yang harus dijalankan belum disebut.")
		}
		if jalur, err = program(arg[0], dir); err != nil {
			return err
		}
	default:
		return errors.New("Permintaan tidak dikenal.")
	}
	mesin, _ := os.Hostname()
	env := []string{"PATH=" + bakuPath, "HOME=" + o.rumah, "USER=" + o.nama, "LOGNAME=" + o.nama, "SHELL=" + o.shell,
		"LANG=C.UTF-8", "NAME=" + mesin, "WSL_DISTRO_NAME=Ubuntu"}
	if tz := os.Getenv("TZ"); tz != "" {
		env = append(env, "TZ="+tz)
	}

	sys := &syscall.SysProcAttr{Setsid: true, Credential: &syscall.Credential{Uid: o.uid, Gid: o.gid, Groups: o.grup}}
	var masuk io.WriteCloser
	var ujung *os.File
	var baca, tutup []*os.File
	var fd []uintptr
	bersih := func(f []*os.File) {
		for _, x := range f {
			x.Close()
		}
	}
	if tty {
		m, s, err := buatPty(kolom, baris)
		if err != nil {
			return fmt.Errorf("Terminal Linux tidak bisa dibuat: %v", err)
		}
		_ = s.Chown(int(o.uid), 5)
		env = append(env, "TERM=xterm-256color", "COLORTERM=truecolor")
		ujung, masuk, baca, tutup = m, m, []*os.File{m}, []*os.File{s}
		fd = []uintptr{s.Fd(), s.Fd(), s.Fd()}
		sys.Setctty = true
	} else {
		for i := 0; i < 3; i++ {
			a, b, err := os.Pipe()
			if err != nil {
				bersih(baca)
				bersih(tutup)
				return err
			}
			if i == 0 {
				masuk, tutup, fd = b, append(tutup, a), append(fd, a.Fd())
			} else {
				baca, tutup, fd = append(baca, a), append(tutup, b), append(fd, b.Fd())
			}
		}
	}
	for _, v := range titipan {
		nama, _, ada := strings.Cut(v, "=")
		if !ada || nama == "" {
			continue
		}
		env = append(slices.DeleteFunc(env, func(e string) bool { return strings.HasPrefix(e, nama+"=") }), v)
	}
	usai := make(chan syscall.WaitStatus, 1)
	kunci.Lock()
	pid, err := syscall.ForkExec(jalur, arg, &syscall.ProcAttr{Dir: dir, Env: env, Files: fd, Sys: sys})
	if err == nil {
		tunggu[pid] = usai
	}
	kunci.Unlock()
	bersih(tutup)
	defer bersih(baca)
	defer masuk.Close()
	if err != nil {
		return fmt.Errorf("%s tidak bisa dijalankan: %v", arg[0], err)
	}

	putus := make(chan struct{})
	go func() {
		defer close(putus)
		var h [5]byte
		b := make([]byte, 64<<10)
		for {
			if _, err := io.ReadFull(r, h[:]); err != nil {
				return
			}
			n := binary.LittleEndian.Uint32(h[1:])
			if n > uint32(len(b)) {
				return
			}
			if _, err := io.ReadFull(r, b[:n]); err != nil {
				return
			}
			switch h[0] {
			case 0:
				_, _ = masuk.Write(b[:n]) // programnya mungkin sudah menutup masukannya
			case 1:
				if !tty {
					masuk.Close()
				}
			case 2:
				if tty && n == 4 {
					ukuran(ujung, binary.LittleEndian.Uint16(b), binary.LittleEndian.Uint16(b[2:]))
				}
			}
		}
	}()

	// diam[i]: sejak kapan pembaca menunggu; 0 selama ia masih mengirim.
	diam := make([]atomic.Int64, len(baca))
	habis := make(chan struct{})
	var semua sync.WaitGroup
	for i, f := range baca {
		diam[i].Store(time.Now().UnixNano())
		semua.Add(1)
		go func() {
			defer semua.Done()
			defer diam[i].Store(1)
			b := make([]byte, 32<<10)
			for {
				diam[i].Store(time.Now().UnixNano())
				n, err := f.Read(b)
				diam[i].Store(0)
				if tty && n > 0 {
					layar.catat(b[:n])
				}
				if n > 0 && p.kirim(byte(1+i), b[:n]) != nil {
					return
				}
				if err != nil {
					return
				}
			}
		}()
	}
	go func() { semua.Wait(); close(habis) }()

	var s syscall.WaitStatus
	select {
	case s = <-usai:
	case <-putus: // jendelanya ditutup, atau Ctrl+C pada perintah tanpa terminal
		_ = syscall.Kill(-pid, syscall.SIGHUP)
		if !tty {
			_ = syscall.Kill(-pid, syscall.SIGTERM)
		}
		return nil
	}
	// Program di latar bisa terus memegang keluarannya: cukup sampai semuanya diam sebentar.
	for sisa := true; sisa; {
		select {
		case <-habis:
			sisa = false
		case <-putus:
			return nil
		case <-time.After(20 * time.Millisecond):
			sisa = false
			for i := range diam {
				if t := diam[i].Load(); t == 0 || time.Now().UnixNano()-t < int64(150*time.Millisecond) {
					sisa = true
				}
			}
		}
	}
	kode := s.ExitStatus()
	if s.Signaled() {
		kode = 128 + int(s.Signal())
	}
	p.selesai(kode)
	return nil
}
