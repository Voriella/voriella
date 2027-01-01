package main

import (
	"archive/tar"
	"compress/gzip"
	"fmt"
	"io"
	"os"
	"path/filepath"
)

// bongkar membuka arsip .tar.gz di Android, tempat aplikasi tidak boleh membuat hard link: isinya disalin.
func bongkar(arsip, tujuan string) error {
	f, err := os.Open(arsip)
	if err != nil {
		return err
	}
	defer f.Close()
	z, err := gzip.NewReader(f)
	if err != nil {
		return err
	}
	akar := func(n string) (string, error) {
		n = filepath.Clean(n)
		if !filepath.IsLocal(n) {
			return "", fmt.Errorf("nama tidak wajar: %q", n)
		}
		// Induknya harus tetap di dalam: tautan dari arsip tidak boleh membawa isi berikutnya keluar.
		d, err := filepath.EvalSymlinks(filepath.Join(tujuan, filepath.Dir(n)))
		if err != nil {
			return "", err
		}
		if r, err := filepath.Rel(tujuan, d); err != nil || !filepath.IsLocal(r) {
			return "", fmt.Errorf("keluar dari folder: %q", n)
		}
		return filepath.Join(d, filepath.Base(n)), nil
	}
	if tujuan, err = filepath.EvalSymlinks(tujuan); err != nil {
		return err
	}
	tulis := func(ke string, r io.Reader, m os.FileMode) error {
		_ = os.Remove(ke)
		w, err := os.OpenFile(ke, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o600)
		if err != nil {
			return err
		}
		if _, err = io.Copy(w, r); err == nil {
			err = w.Chmod(m)
		}
		if e := w.Close(); err == nil {
			err = e
		}
		return err
	}
	for t := tar.NewReader(z); ; {
		h, err := t.Next()
		if err == io.EOF {
			return nil
		}
		if err != nil {
			return err
		}
		if filepath.Clean(h.Name) == "." {
			continue
		}
		ke, err := akar(h.Name)
		if err != nil {
			return err
		}
		m := h.FileInfo().Mode() & (os.ModePerm | os.ModeSetuid | os.ModeSetgid | os.ModeSticky)
		switch h.Typeflag {
		case tar.TypeDir:
			if err = os.Mkdir(ke, 0o700); os.IsExist(err) {
				err = nil
			}
			if err == nil {
				err = os.Chmod(ke, m|0o700)
			}
		case tar.TypeReg:
			err = tulis(ke, t, m)
		case tar.TypeSymlink:
			_ = os.Remove(ke)
			err = os.Symlink(h.Linkname, ke)
		case tar.TypeLink:
			var dari string
			var a *os.File
			if dari, err = akar(h.Linkname); err == nil {
				if a, err = os.Open(dari); err == nil {
					err = tulis(ke, a, m)
					a.Close()
				}
			}
		}
		if err != nil {
			return fmt.Errorf("%s: %w", h.Name, err)
		}
	}
}
