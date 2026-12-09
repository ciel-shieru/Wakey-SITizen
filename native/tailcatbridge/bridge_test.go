package tailcatbridge

import (
	"testing"

	"github.com/tailscale/tailcat"
	"tailscale.com/tailcfg"
)

func address(host string) string {
	k := tailcat.NewPrivateKey()
	k.Public.Region = []*tailcfg.DERPRegion{{RegionID: 1, Nodes: []*tailcfg.DERPNode{{Name: "1", RegionID: 1, HostName: host, IPv4: "192.0.2.1", IPv6: "2001:db8::1"}}}}
	return string(k.Public.Addr())
}

func TestSanitizeAddress(t *testing.T) {
	good := address("tc12a.ipn.dev")
	clean, err := SanitizeAddress(good)
	if err != nil {
		t.Fatal(err)
	}
	ci, err := tailcat.ParseAddr(tailcat.Addr(clean))
	if err != nil {
		t.Fatal(err)
	}
	if ci.Region[0].Nodes[0].IPv4 != "" || ci.Region[0].Nodes[0].IPv6 != "" {
		t.Fatal("IP overrides survived")
	}
	if _, err := SanitizeAddress(address("evil.example")); err == nil {
		t.Fatal("accepted untrusted relay")
	}
	if _, err := SanitizeAddress("invalid"); err == nil {
		t.Fatal("accepted invalid address")
	}
}

func TestIdentity(t *testing.T) {
	identity, err := NewIdentity()
	if err != nil {
		t.Fatal(err)
	}
	first, err := PublicKey(identity)
	if err != nil {
		t.Fatal(err)
	}
	second, err := PublicKey(identity)
	if err != nil || first != second {
		t.Fatal("identity is unstable")
	}
}

func TestRejectsUnapprovedRequests(t *testing.T) {
	for _, path := range []string{"/other", "https://evil.example/status", "/status?x=1", "/wakey-sitizen/timetable.json?other=1"} {
		if _, err := Request("", "", 1, "GET", path, "token", ""); err == nil {
			t.Fatalf("accepted %s", path)
		}
	}
}
