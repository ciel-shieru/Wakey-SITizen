// Package tailcatbridge provides a narrowly scoped gomobile transport boundary.
package tailcatbridge

import (
	"context"
	"errors"
	"io"
	"net"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/tailscale/tailcat"
	"tailscale.com/types/key"
)

var relayName = regexp.MustCompile(`^tc[0-9]+[a-z]\.ipn\.dev$`)
var operation sync.Mutex

// NewIdentity generates a node key. The caller must encrypt it before persistence.
func NewIdentity() (string, error) {
	k := key.NewNode()
	b, err := k.MarshalText()
	return string(b), err
}

func parseKey(s string) (key.NodePrivate, error) {
	var k key.NodePrivate
	err := k.UnmarshalText([]byte(s))
	if err != nil || k.IsZero() {
		return k, errors.New("invalid identity")
	}
	return k, nil
}

func PublicKey(identity string) (string, error) {
	k, err := parseKey(identity)
	if err != nil {
		return "", err
	}
	return k.Public().String(), nil
}

// SanitizeAddress rejects unsafe relays and strips caller-supplied IP overrides.
// A full region is mandatory, so Tailcat never needs to fetch a relay map.
func SanitizeAddress(address string) (string, error) {
	ci, err := tailcat.ParseAddr(tailcat.Addr(address))
	if err != nil || ci.ServerPublic.IsZero() || ci.ServerDiscoPublic.IsZero() || ci.PresharedKey.IsZero() || len(ci.Region) != 1 || ci.Region[0] == nil || len(ci.Region[0].Nodes) == 0 {
		return "", errors.New("invalid Tailcat address")
	}
	for _, n := range ci.Region[0].Nodes {
		if n == nil || !relayName.MatchString(n.HostName) || n.InsecureForTests || n.CertName != "" || (n.DERPPort != 0 && n.DERPPort != 443) || (n.STUNPort != 0 && n.STUNPort != 3478) {
			return "", errors.New("invalid Tailcat relay")
		}
		n.IPv4, n.IPv6 = "", ""
	}
	ci.RegionID = 0
	return string(ci.Addr()), nil
}

func PeerKey(address string) (string, error) {
	clean, err := SanitizeAddress(address)
	if err != nil {
		return "", err
	}
	ci, err := tailcat.ParseAddr(tailcat.Addr(clean))
	if err != nil {
		return "", errors.New("invalid Tailcat address")
	}
	return ci.ServerPublic.NodePublic.String(), nil
}

// Request executes one bounded request. Only the protocol's fixed paths are accepted.
// Returned errors deliberately exclude addresses, credentials and response content.
func Request(identity, address string, port int, method, path, token, body string) (string, error) {
	operation.Lock()
	defer operation.Unlock()
	if port < 1 || port > 65535 || strings.ContainsAny(token, "\r\n") {
		return "", errors.New("invalid request")
	}
	u, err := url.ParseRequestURI(path)
	if err != nil || u.IsAbs() || u.Host != "" || u.Fragment != "" {
		return "", errors.New("invalid request")
	}
	allowed := (method == "GET" && (u.Path == "/wakey-sitizen/timetable.json" || u.Path == "/status")) || (method == "POST" && (u.Path == "/refresh" || u.Path == "/request" || u.Path == "/finish"))
	if !allowed || (u.Path != "/wakey-sitizen/timetable.json" && u.RawQuery != "") || (u.Path != "/request" && u.Path != "/finish" && token == "") {
		return "", errors.New("invalid request")
	}
	if u.Path == "/wakey-sitizen/timetable.json" {
		for k, v := range u.Query() {
			if (k != "date" && k != "end_date") || len(v) != 1 {
				return "", errors.New("invalid query")
			}
		}
	}
	clean, err := SanitizeAddress(address)
	if err != nil {
		return "", err
	}
	k, err := parseKey(identity)
	if err != nil {
		return "", err
	}
	c := &tailcat.Client{Server: tailcat.Addr(clean), Key: k, Logf: func(string, ...any) {}}
	defer c.Close()
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	transport := &http.Transport{Proxy: nil, DisableKeepAlives: true, DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) { return c.DialTCPPort(ctx, uint16(port)) }}
	defer transport.CloseIdleConnections()
	client := &http.Client{Transport: transport, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	req, err := http.NewRequestWithContext(ctx, method, "http://tailcat"+path, strings.NewReader(body))
	if err != nil {
		return "", errors.New("invalid request")
	}
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	if method == "POST" {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, err := client.Do(req)
	if err != nil {
		return "", errors.New("Tailcat request failed")
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024+1))
	if err != nil || len(data) > 4*1024*1024 {
		return "", errors.New("Tailcat response too large or unreadable")
	}
	return strconv.Itoa(resp.StatusCode) + "\n" + string(data), nil
}
