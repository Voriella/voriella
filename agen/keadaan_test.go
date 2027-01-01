package main

import (
	"context"
	"io"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"testing"
)

func TestEkor(t *testing.T) {
	for _, u := range []struct {
		masuk []string
		mau   []string
	}{
		{[]string{"\x1b]0;root@voriella: ~\x07\x1b[01;32mroot@voriella\x1b[00m:\x1b[01;34m~\x1b[00m# ls\r\n", "a  b\r\n"}, []string{"root@voriella:~# ls", "a  b"}},
		{[]string{"10%\r50%\r100%\r\n"}, []string{"100%"}},
		{[]string{"# lz\b \bs\r\n"}, []string{"# ls"}},
		{[]string{"# htop\r\n\x1b[?1049h", "CPU 10%"}, []string{}},
		{[]string{"# htop\r\n\x1b[?1049h", "CPU", "\x1b[?1049l# \r\n"}, []string{"#"}},
		{[]string{"1\r\n2\r\n3\r\n4\r\n"}, []string{"2", "3", "4"}},
	} {
		var e ekor
		for _, m := range u.masuk {
			e.catat([]byte(m))
		}
		if d := e.baris(); !reflect.DeepEqual(d, u.mau) {
			t.Errorf("%q: %q, mau %q", u.masuk, d, u.mau)
		}
	}
}

func namaWadah(semua []wadah) []string {
	hasil := []string{}
	for _, w := range semua {
		hasil = append(hasil, w.Nama)
	}
	return hasil
}

func TestWadahKubernetesTersembunyi(t *testing.T) {
	folder := t.TempDir()
	for id, isi := range map[string]string{
		"a": `{"ID":"a","Name":"/pg","Config":{"Image":"postgres","Labels":null}}`,
		"b": `{"ID":"b","Name":"/k8s_POD_web","Config":{"Image":"pause","Labels":{"io.kubernetes.pod.uid":"1"}}}`,
	} {
		_ = os.Mkdir(filepath.Join(folder, id), 0o755)
		_ = os.WriteFile(filepath.Join(folder, id, "config.v2.json"), []byte(isi), 0o644)
	}
	if d := namaWadah(wadahTersimpan(folder)); !reflect.DeepEqual(d, []string{"pg"}) {
		t.Errorf("tersimpan: %q", d)
	}

	jalur := filepath.Join(folder, "docker.sock")
	l, err := net.Listen("unix", jalur)
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	go http.Serve(l, http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		_, _ = io.WriteString(w, `[{"Id":"a","Names":["/pg"],"State":"running","Labels":{}},
			{"Id":"b","Names":["/k8s_web"],"State":"running","Labels":{"io.kubernetes.pod.uid":"1"}}]`)
	}))
	lama := klienDocker
	defer func() { klienDocker = lama }()
	klienDocker = &http.Client{Transport: &http.Transport{DialContext: func(context.Context, string, string) (net.Conn, error) {
		return net.Dial("unix", jalur)
	}}}
	if semua, err := wadahHidup(); err != nil || !reflect.DeepEqual(namaWadah(semua), []string{"pg"}) {
		t.Errorf("hidup: %+v %v", semua, err)
	}
}
