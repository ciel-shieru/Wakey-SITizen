# ADR-0025: Opt-in Tailcat transport for Remote Server

## Status

Accepted

## Date

2026-12-02

## Context

Remote Server discovery currently contacts the user's saved SIT-ICS-Go URL directly; Device Calendar discovery has no need for this network transport. Users need an optional way to reach their own server through Tailcat without installing a VPN or relying on Google Play Services (GMS). SIT-ICS-Go implements a version 1 Tailcat pairing contract for locally approved companions. This ADR adopts that contract for the Android client.

The drivers are explicit opt-in, server approval and per-device credentials, protection of the phone's identity, bounded network use, no silent downgrade to direct networking, and retention of existing timetable and status behavior. This decision adds a transport exception to the configured-server-only rule; it does not authorize arbitrary application endpoints.

## Decision

Embed Go Tailcat v0.8.0 built with Go 1.27.4 as a pinned gomobile AAR, and use JourneyApps ZXing embedded for offline QR scanning. Pin and verify dependencies according to project policy. Do not use tsnet, an Android VPN, or GMS.

Tailcat is active only when the persisted discovery mode is `RemoteServer` and the persisted Tailcat toggle is on. The toggle defaults off, including for existing installations. When on, offer QR pairing even if a device is already paired. When off, retain the existing direct Remote Server transport. In other discovery modes do not initialize a Tailcat identity or relay. When Tailcat is on but unpaired or any Tailcat operation fails, report failure and never fall back to direct transport.

Maintain one persistent phone identity. Protect its private key with Android Keystore-backed AES-GCM; store the encrypted key, approved server address, port and per-device application credential in DataStore. Keep invitation, temporary peer and polling state in memory only. Do not replace the current paired configuration unless the laptop approves the new pairing and the entire replacement is ready to persist atomically; cancellation, denial, expiry and other failure leave the prior pairing usable.

For operational requests, use at most one bounded Go `DialTCPPort` HTTP request at a time and close it after use. Disable HTTP redirects and proxies. Restrict application requests to `GET /wakey-sitizen/timetable.json` (including existing `date` and `end_date` query behavior), `GET /status`, and `POST /refresh` on the approved server. Preserve the existing status display and persisted-mode gates. The pairing requests described below are the sole additional application endpoints.

### Transport boundary

The full Tailcat addresses supplied for pairing and for the approved operational peer each include the public upstream relay endpoint; use only the default public relay. Do not perform an external relay-map lookup. Validate its hostname against `tc[0-9]+[a-z].ipn.dev`, require standard ports and a pre-shared key (PSK), discard QR-supplied IP addresses and alternate certificate overrides, and reject insecure TLS. Apply these restrictions to both pairing and operational addresses. Permit network traffic to that validated relay only as needed for this transport, in addition to the configured server. This is a scoped transport-only exception, not permission for other hosts, arbitrary URLs or application requests.

### Version 1 pairing contract

The QR payload is `sit-ics-pair:v1:` followed by UTF-8 JSON with `version: 1`, `address`, `port`, `expires`, and `token`. `expires` is an RFC 3339 timestamp. Treat the entire invitation as a secret. The server issues a single-use invitation valid for five minutes and independently enforces expiry and single use; the phone rejects an already expired invitation or one more than five minutes ahead. The address describes an isolated temporary peer whose public node key differs from the stable operational peer returned on approval.

The phone connects to the temporary peer and sends `POST /request` with JSON `{ "token": "<invitation token>" }`. On HTTP 200, the server returns `{ "request_id": "...", "finish_token": "..." }` and the operator can approve the request locally. The phone polls `POST /finish` with JSON `{ "request_id": "...", "token": "<finish token>" }` over a connection authenticated with the same phone WireGuard key. HTTP 409 indicates pending approval, 410 indicates expiry, and HTTP 200 returns `{ "address": "...", "port": <port>, "bearer": "..." }` after approval. Invalid or mismatched claims are rejected. The same peer can retry a successful claim until expiry if its response is lost. Polling is bounded by expiry and cancellation.

Validate the approved operational address under the transport boundary above and require a different server public node key before persisting it and its per-device bearer credential. Use the same phone node key for permanent access, and send the bearer credential only on permanent operational HTTP requests. Server authorization binds that credential to the phone's WireGuard identity. Server credential management remains outside this Android-side decision.

## Relationship to earlier decisions

- **ADR-0002:** extends Remote Server discovery with an optional transport; the JSON contract and Device Calendar mode remain in place.
- **ADR-0009:** extends the production dependency allowlist for the pinned Tailcat gomobile AAR and offline ZXing scanner, retaining version verification and the no-GMS rule.
- **ADR-0011:** extends Remote Server settings with the opt-in control and pairing action; persisted discovery mode remains authoritative.
- **ADR-0022:** retains its persisted-mode gate, status presentation, fixed methods and redirect prohibition while allowing the approved Tailcat transport.
- **ADR-0023:** retains isolated forecast behavior and inclusive range query parameters through either selected Remote Server transport.

Where these records or the existing configured-server-only network rule appear to conflict, this ADR's narrowly scoped relay and pairing exception governs Tailcat; the prior restrictions otherwise remain valid.

## Alternatives considered

- **Keep direct Remote Server only:** preserves the smallest dependency and network surface, but does not provide the requested private remote access and approval workflow.
- **Use a device VPN or tsnet:** could provide broader connectivity, but introduces system-wide networking or a different control-plane dependency and exceeds the requested application-scoped transport.
- **Embedded Tailcat with direct fallback:** improves apparent availability but could silently bypass the user's chosen transport and security expectations, so failures remain visible instead.

## Consequences

The default and existing installs retain direct behavior until the user opts in; switching modes does not create relay activity. The app gains an offline scanner, embedded native runtime, encrypted identity storage and an approval state machine, increasing binary size, build and security maintenance, and testing requirements. Relay availability and a server with Tailcat enabled are required while enabled. Failed replacement pairing does not erase the existing pairing; rollback is to turn the toggle off and use the previously configured direct server. Key loss or DataStore restoration without its Keystore key requires pairing again. The relay can observe connection metadata, while traffic and application credentials require the stated secure transport and validation. Server-side authorization and credential management remain the server owner’s responsibility.
