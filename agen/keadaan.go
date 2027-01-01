package main

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
	"syscall"
	"time"
)

// Keadaan untuk layar utama HP. Bertanya tidak pernah menyalakan Docker.

type wadah struct {
	Id    string `json:"id"`
	Nama  string `json:"nama"`
	Citra string `json:"citra"`
	Jalan bool   `json:"jalan"`
	Port  []int  `json:"port"`
}

type laporan struct {
	Docker string   `json:"docker"` // "tidak ada", "mati", atau "menyala"
	Wadah  []wadah  `json:"wadah"`
	Layar  []string `json:"layar"` // baris terakhir di terminal yang dipakai terakhir
}

var klienDocker = &http.Client{Transport: &http.Transport{
	DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
		var d net.Dialer
		return d.DialContext(ctx, "unix", soketDocker)
	},
	MaxIdleConns: 1, IdleConnTimeout: 20 * time.Second,
}}

func mintaDocker(cara, jalur string, tunggu time.Duration, hasil any) error {
	ctx, batal := context.WithTimeout(context.Background(), tunggu)
	defer batal()
	q, err := http.NewRequestWithContext(ctx, cara, "http://docker"+jalur, nil)
	if err != nil {
		return err
	}
	j, err := klienDocker.Do(q)
	if err != nil {
		return err
	}
	defer j.Body.Close()
	if j.StatusCode >= 400 {
		var g struct{ Message string }
		_ = json.NewDecoder(io.LimitReader(j.Body, 1<<16)).Decode(&g)
		if g.Message == "" {
			g.Message = j.Status
		}
		return errors.New(g.Message)
	}
	if hasil == nil {
		_, _ = io.Copy(io.Discard, j.Body)
		return nil
	}
	return json.NewDecoder(j.Body).Decode(hasil)
}

func laporkan() []byte {
	l := laporan{Docker: "tidak ada", Wadah: []wadah{}, Layar: layar.baris()}
	if adaDocker() {
		l.Docker = "mati"
		docker.Lock()
		hidup := docker.pid != 0
		docker.Unlock()
		if hidup {
			if w, err := wadahHidup(); err == nil {
				l.Docker, l.Wadah = "menyala", w
			} else {
				l.Docker = "memulai"
			}
		} else {
			l.Wadah = wadahTersimpan("/var/lib/docker/containers")
		}
	}
	sort.SliceStable(l.Wadah, func(i, j int) bool {
		if l.Wadah[i].Jalan != l.Wadah[j].Jalan {
			return l.Wadah[i].Jalan
		}
		return l.Wadah[i].Nama < l.Wadah[j].Nama
	})
	b, _ := json.Marshal(l)
	return b
}

// milikKubernetes: diatur Kubernetes, bukan pengguna. Yang dihentikan dari sini akan dinyalakannya lagi.
func milikKubernetes(label map[string]string) bool {
	return label["io.kubernetes.pod.uid"] != ""
}

func wadahHidup() ([]wadah, error) {
	var semua []struct {
		Id, Image, State string
		Names            []string
		Ports            []struct{ PublicPort int }
		Labels           map[string]string
	}
	if err := mintaDocker("GET", "/containers/json?all=1", 3*time.Second, &semua); err != nil {
		return nil, err
	}
	hasil := []wadah{}
	for _, s := range semua {
		if milikKubernetes(s.Labels) {
			continue
		}
		w := wadah{Id: s.Id, Citra: s.Image, Jalan: s.State == "running", Port: []int{}}
		if len(s.Names) > 0 {
			w.Nama = strings.TrimPrefix(s.Names[0], "/")
		}
		ada := map[int]bool{0: true}
		for _, p := range s.Ports { // sekali untuk IPv4 dan sekali untuk IPv6
			if !ada[p.PublicPort] {
				ada[p.PublicPort] = true
				w.Port = append(w.Port, p.PublicPort)
			}
		}
		hasil = append(hasil, w)
	}
	return hasil, nil
}

// wadahTersimpan membaca catatan Docker sendiri, selama dockerd mati.
func wadahTersimpan(folder string) []wadah {
	hasil := []wadah{}
	semua, _ := filepath.Glob(folder + "/*/config.v2.json")
	for _, nama := range semua {
		var c struct {
			ID, Name string
			Config   struct {
				Image  string
				Labels map[string]string
			}
		}
		isi, _ := os.ReadFile(nama)
		if json.Unmarshal(isi, &c) == nil && c.ID != "" && !milikKubernetes(c.Config.Labels) {
			hasil = append(hasil, wadah{Id: c.ID, Nama: strings.TrimPrefix(c.Name, "/"), Citra: c.Config.Image, Port: []int{}})
		}
	}
	return hasil
}

// aturWadah: "mulai" dan "henti" untuk satu container, "nyala" dan "padam" untuk Docker sendiri.
func aturWadah(apa, id string) error {
	if !adaDocker() {
		return errors.New("Docker belum terpasang di Ubuntu.")
	}
	switch apa {
	case "nyala":
		return mintaDocker("GET", "/_ping", 60*time.Second, nil)
	case "padam":
		docker.Lock()
		pid, usai := docker.pid, docker.usai
		docker.Unlock()
		if pid == 0 {
			return nil
		}
		klienDocker.CloseIdleConnections()
		_ = syscall.Kill(pid, syscall.SIGTERM)
		select {
		case <-usai:
			return nil
		case <-time.After(20 * time.Second):
			return errors.New("Docker belum mau berhenti.")
		}
	case "mulai":
		return mintaDocker("POST", "/containers/"+url.PathEscape(id)+"/start", 90*time.Second, nil)
	case "henti":
		return mintaDocker("POST", "/containers/"+url.PathEscape(id)+"/stop?t=5", 30*time.Second, nil)
	}
	return errors.New("Permintaan tidak dikenal.")
}

// ---- Baris terakhir di terminal ----

type ekor struct {
	sync.Mutex
	isi   []byte
	penuh bool // program satu layar penuh, misalnya htop
}

var layar ekor

var (
	kendali = regexp.MustCompile("\x1b\\][^\x07\x1b]*(\x07|\x1b\\\\)|\x1b\\[[0-?]*[ -/]*[@-~]|\x1b[()][A-Za-z0-9]|\x1b[@-Z\\\\^_=>]")
	layarA  = regexp.MustCompile("\x1b\\[\\?(1049|47|1047)([hl])")
)

func (e *ekor) catat(b []byte) {
	e.Lock()
	defer e.Unlock()
	if a := layarA.FindAllSubmatch(b, -1); a != nil {
		e.penuh = a[len(a)-1][2][0] == 'h'
		e.isi = nil
	}
	if e.penuh {
		return
	}
	if len(b) > 4096 {
		b = b[len(b)-4096:]
	}
	e.isi = append(e.isi, b...)
	if len(e.isi) > 8192 {
		e.isi = append([]byte(nil), e.isi[len(e.isi)-4096:]...)
	}
}

func (e *ekor) baris() []string {
	e.Lock()
	isi, penuh := string(e.isi), e.penuh
	e.Unlock()
	hasil := []string{}
	if penuh {
		return hasil
	}
	r := bufio.NewScanner(strings.NewReader(kendali.ReplaceAllString(isi, "")))
	for r.Scan() {
		b := strings.TrimRight(r.Text(), "\r ")
		if i := strings.LastIndexByte(b, '\r'); i >= 0 { // baris kemajuan yang ditulis ulang
			b = b[i+1:]
		}
		huruf := []rune{}
		for _, h := range b {
			switch {
			case h == '\b':
				if len(huruf) > 0 {
					huruf = huruf[:len(huruf)-1]
				}
			case h >= ' ' && h != 0x7f:
				huruf = append(huruf, h)
			}
		}
		if b = strings.TrimSpace(string(huruf)); b != "" {
			if len(huruf) > 160 {
				b = string(huruf[:160])
			}
			hasil = append(hasil, b)
		}
	}
	return hasil[max(0, len(hasil)-3):]
}
