package main

import "testing"

// The bundled news snapshot stores numeric ids, while the API contract uses
// strings. Loading the seed must accept both so an offline backend can start.
func TestLoadSeedAcceptsNumericNewsIDs(t *testing.T) {
	seed, err := loadSeed("seed")
	if err != nil {
		t.Fatalf("loadSeed: %v", err)
	}
	if len(seed.Stocks) == 0 {
		t.Fatal("seed has no stocks")
	}
	if len(seed.News) == 0 {
		t.Fatal("seed has no news")
	}
	if seed.News[0].ID == "" {
		t.Fatal("seed news id was not normalized")
	}
	if seed.News[0].Title == "" {
		t.Fatal("seed news title is empty")
	}
}

// The bundled general-info snapshot carries fresh 52-week and all-time
// high/low values that overlay the stocks.json snapshot in stock detail.
func TestBundledGeneralInfo(t *testing.T) {
	s := &server{seedDir: "seed"}
	info, ok := s.bundledGeneralInfo("NABIL")
	if !ok {
		t.Fatal("NABIL general info missing from seed")
	}
	if info["fiftyTwoWeekHigh"] != 581.0 || info["fiftyTwoWeekLow"] != 485.0 {
		t.Fatalf("unexpected 52-week values: %v / %v", info["fiftyTwoWeekHigh"], info["fiftyTwoWeekLow"])
	}
	if _, ok := s.bundledGeneralInfo("NOSUCHSYMBOL"); ok {
		t.Fatal("unknown symbol unexpectedly resolved")
	}
}
