# Xray integration

Engine: Xray-core v26.11.9, built through libXray v26.11.9 (invoke API 3).

## TLS verification (tlsSettings)
| Field | Type | Link parameter |
| --- | --- | --- |
| pinnedPeerCertSha256 | string: 64 hex characters per pin, comma separated | pcs |
| verifyPeerCertByName | string: names, comma separated | vcn |

`allowInsecure` is refused. Pins and names apply to TLS only, not REALITY.
Source: https://xtls.github.io/en/config/transports/tls.html (current docs; CI checks against v26.11.9).

## Imported JSON
Used: outbounds (vless, vmess, trojan, freedom, blackhole, dns), dns, routing.
The first outbound must be the proxy. HTTP headers and unknown outbound properties pass through unchanged.
Reported as not used: inbounds (replaced by the tunnel), log, policy, stats and other sections.
Added: a rule sending the connection-test host through the server, and a DNS rule when a dns section exists.
Refused: geosite/geoip/ext rules, balancers, process rules, FakeDNS, localhost DNS, chained proxies.
Share links have no standard field for custom headers; manual editing comes with the Profile Builder.

## UDP
VLESS, VMess and Trojan carry UDP inside the transport connection; the server must allow it.
VLESS with flow xtls-rprx-vision blocks UDP 443. No combination is verified on a device yet.
