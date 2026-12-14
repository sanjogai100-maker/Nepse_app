package main

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net/http"
	"strings"
	"sync"
	"time"
)

const (
	userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
	chartRef  = "https://charts.nepsesharehub.com/"
)

type cacheEntry struct {
	body    []byte
	expires time.Time
}

type fetcher struct {
	client *http.Client
	store  *Store

	mu      sync.Mutex
	entries map[string]cacheEntry
	locks   map[string]*sync.Mutex
}

// newFetcher builds the cached upstream fetcher. The SQLite store (when
// non-nil) is the persistent cache layer; the legacy cacheDir argument is
// ignored and kept only for call-site compatibility.
func newFetcher(cacheDir string, store *Store) *fetcher {
	_ = cacheDir
	return &fetcher{
		client:  &http.Client{Timeout: 20 * time.Second},
		store:   store,
		entries: make(map[string]cacheEntry),
		locks:   make(map[string]*sync.Mutex),
	}
}

func (f *fetcher) keyLock(key string) *sync.Mutex {
	f.mu.Lock()
	defer f.mu.Unlock()
	l, ok := f.locks[key]
	if !ok {
		l = &sync.Mutex{}
		f.locks[key] = l
	}
	return l
}

// get returns a cached body when fresh. On upstream failure it falls back to
// the last good body (in memory, then on disk) so endpoints keep working when
// the network is down.
func (f *fetcher) get(ctx context.Context, key, url string, ttl time.Duration) ([]byte, error) {
	l := f.keyLock(key)
	l.Lock()
	defer l.Unlock()

	f.mu.Lock()
	entry, ok := f.entries[key]
	f.mu.Unlock()
	if ok && time.Now().Before(entry.expires) {
		return entry.body, nil
	}
	if f.store != nil {
		if body, exp, hit := f.store.cacheGet(key); hit && time.Now().Before(exp) {
			f.mu.Lock()
			f.entries[key] = cacheEntry{body: body, expires: exp}
			f.mu.Unlock()
			return body, nil
		}
	}

	body, err := f.fetch(ctx, url)
	if err == nil {
		expires := time.Now().Add(ttl)
		f.mu.Lock()
		f.entries[key] = cacheEntry{body: body, expires: expires}
		f.mu.Unlock()
		if f.store != nil {
			f.store.cachePut(key, body, expires)
		}
		return body, nil
	}

	if ok {
		log.Printf("upstream %s failed (%v); serving stale memory cache", key, err)
		return entry.body, nil
	}
	if f.store != nil {
		if body, _, hit := f.store.cacheGet(key); hit {
			log.Printf("upstream %s failed (%v); serving sqlite cache", key, err)
			return body, nil
		}
	}
	return nil, err
}

func (f *fetcher) fetch(ctx context.Context, url string) ([]byte, error) {
	if !strings.HasPrefix(url, "http") {
		return nil, errors.New("invalid upstream url")
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", userAgent)
	req.Header.Set("Accept", "application/json, text/plain, */*")
	req.Header.Set("Accept-Language", "en-US,en;q=0.9")
	if strings.Contains(url, "sharehubnepal.com") || strings.Contains(url, "nepsesharehub.com") {
		req.Header.Set("Referer", chartRef)
	}
	resp, err := f.client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 32<<20))
	if err != nil {
		return nil, err
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, errors.New("upstream status " + resp.Status)
	}
	return body, nil
}

func (f *fetcher) getJSON(ctx context.Context, key, url string, ttl time.Duration, out any) error {
	body, err := f.get(ctx, key, url, ttl)
	if err != nil {
		return err
	}
	return json.Unmarshal(body, out)
}

// persist is kept for compatibility; the SQLite cache above replaced the
// old per-key .cache files.
func (f *fetcher) persist(key string, body []byte) {
	if f.store != nil {
		f.store.cachePut(key, body, time.Now().Add(time.Hour))
	}
}
