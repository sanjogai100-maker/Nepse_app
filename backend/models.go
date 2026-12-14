package main

import "encoding/json"

// Stock is the normalized security model shared by every endpoint the Android
// client consumes. Field names are part of the public API contract.
type Stock struct {
	Symbol           string  `json:"symbol"`
	Name             string  `json:"name"`
	LTP              float64 `json:"ltp"`
	Change           float64 `json:"change"`
	ChangePercent    float64 `json:"changePercent"`
	IconURL          string  `json:"iconUrl"`
	Sector           string  `json:"sector"`
	Open             float64 `json:"open"`
	High             float64 `json:"high"`
	Low              float64 `json:"low"`
	PreviousClose    float64 `json:"previousClose"`
	Turnover         float64 `json:"turnover"`
	Volume           int64   `json:"volume"`
	Transactions     int64   `json:"transactions"`
	MarketCap        float64 `json:"marketCap"`
	FloatCap         float64 `json:"floatCap"`
	EPS              float64 `json:"eps"`
	PERatio          float64 `json:"peRatio"`
	BookValue        float64 `json:"bookValue"`
	FiftyTwoWeekHigh float64 `json:"fiftyTwoWeekHigh"`
	FiftyTwoWeekLow  float64 `json:"fiftyTwoWeekLow"`
	OneYearYield     float64 `json:"oneYearYield"`
	ListedShares     int64   `json:"listedShares"`
	PublicShares     int64   `json:"publicShares"`
	PromoterShares   int64   `json:"promoterShares"`
	PaidUpCapital    float64 `json:"paidUpCapital"`
	FaceValue        float64 `json:"faceValue"`
	InstrumentType   string  `json:"instrumentType"`
	FiscalYear       string  `json:"fiscalYear"`
	LastUpdatedTime  string  `json:"lastUpdatedTime"`
}

type IndexItem struct {
	Name          string  `json:"name"`
	Symbol        string  `json:"symbol"`
	CurrentValue  float64 `json:"currentValue"`
	Change        float64 `json:"change"`
	ChangePercent float64 `json:"changePercent"`
	Sector        *string `json:"sector"`
	Sub           bool    `json:"sub,omitempty"`
}

type Mover struct {
	Symbol        string  `json:"symbol"`
	Name          string  `json:"name"`
	Icon          string  `json:"icon"`
	IconURL       string  `json:"iconUrl,omitempty"`
	LTP           float64 `json:"ltp"`
	Change        float64 `json:"change"`
	ChangePercent float64 `json:"changePercent"`
}

type Candle struct {
	Time   int64   `json:"t"`
	Open   float64 `json:"o"`
	High   float64 `json:"h"`
	Low    float64 `json:"l"`
	Close  float64 `json:"c"`
	Volume float64 `json:"v"`
}

type NewsID string

// UnmarshalJSON accepts both numeric app-snapshot ids and string API ids.
func (n *NewsID) UnmarshalJSON(b []byte) error {
	trimmed := string(b)
	if trimmed == "null" || trimmed == "" {
		*n = ""
		return nil
	}
	if trimmed[0] == '"' {
		var v string
		if err := json.Unmarshal(b, &v); err != nil {
			return err
		}
		*n = NewsID(v)
		return nil
	}
	*n = NewsID(trimmed)
	return nil
}

type NewsEngagements struct {
	ReactionCount int `json:"reactionCount"`
	CommentCount  int `json:"commentCount"`
	ShareCount    int `json:"shareCount"`
}

type NewsItem struct {
	ID          NewsID          `json:"id"`
	Title       string          `json:"title"`
	Description string          `json:"description"`
	ImageURL    string          `json:"imageUrl"`
	CreatedDate string          `json:"createdDate"`
	LaunchURL   string          `json:"launchUrl"`
	Vendor      string          `json:"vendor"`
	Engagements NewsEngagements `json:"engagements"`
}

type Broker struct {
	ID             int     `json:"id"`
	Code           string  `json:"code"`
	Name           string  `json:"name"`
	ImageURL       string  `json:"imageUrl"`
	Rating         float64 `json:"rating"`
	Ratings        int     `json:"ratings"`
	Turnover30     float64 `json:"turnover30"`
	LatestTurnover float64 `json:"latestTurnover"`
	Branches       int     `json:"branches"`
	TransferDays   float64 `json:"transferDays"`
	DepositDays    float64 `json:"depositDays"`
}

type ToolStock struct {
	Symbol        string         `json:"symbol"`
	Name          string         `json:"name"`
	IconURL       string         `json:"iconUrl"`
	LTP           float64        `json:"ltp"`
	Change        float64        `json:"change"`
	ChangePercent float64        `json:"changePercent"`
	Sector        string         `json:"sector,omitempty"`
	Extra         map[string]any `json:"extra,omitempty"`
}
