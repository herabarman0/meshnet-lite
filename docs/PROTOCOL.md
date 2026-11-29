# MeshNet Wire & Security Protocol Specification (v2)

## 1. Binary Wire Header (30 Bytes, Big-Endian)

Every core frame transmitted over BLE, Wi-Fi Direct, LAN UDP/TCP, Nearby Connections, Ultrasonic, LoRa, or the Internet Bridge uses the fixed 30-byte `Packet` header:

| Offset | Size | Field | Description |
| --- | --- | --- | --- |
| `0` | `1` | `version` | Protocol version (`0x02`) |
| `1` | `1` | `attempt \| type` | High nibble: retry attempt (`0..15`), Low nibble: packet type (`1..10`) |
| `2` | `1` | `ttl` | Remaining hop budget (`0..255`) |
| `3` | `1` | `priority` | QoS lane (`0..255`: `<64` Bulk, `100` Normal, `180+` Urgent, `250+` SOS) |
| `4` | `8` | `msgId` | Signed 64-bit unique message identifier |
| `12` | `4` | `src` | Source 32-bit node identifier |
| `16` | `4` | `dst` | Destination node ID (`>= 0`) or Zone address (`0x80000000 \| zoneId`) |
| `20` | `4` | `srcZone` | Sender zone index (`-1` if unlocated) |
| `24` | `4` | `dstZone` | Target zone index (`-1` if unknown) |
| `28` | `2` | `payloadLen` | Unsigned 16-bit payload byte length (`0..65535`) |
| `30` | `N` | `payload` | Packet payload (`N = payloadLen`) |

### Packet Types (`type` = byte 1 low nibble)
- `1` `TYPE_DATA` — End-to-end encrypted data / onion envelope / mini-app frame
- `2` `TYPE_ACK` — End-to-end delivery receipt
- `3` `TYPE_HELLO` — Neighbor liveness, leaf battery state, mobility, PoW Sybil nonce
- `4` `TYPE_PUBLISH` — Local presence registration into home-zone directory
- `5` `TYPE_LOOKUP` — Node zone location query
- `6` `TYPE_LOOKUP_REPLY` — Zone lookup response
- `7` `TYPE_CHUNK` — Large blob / photo / OTA chunk with Reed-Solomon FEC parity
- `8` `TYPE_VOICE` — Real-time PTT audio & adaptive multi-hop RTP audio/video frame
- `9` `TYPE_GOSSIP` — ECDSA-signed zone membership / location summary digest
- `10` `TYPE_DHT` — Kademlia XOR DHT `STORE` / `FIND_VALUE` / `STORE_REPLY`

---

## 2. Routing, Discovery & Energy Policy

- **Zone Addressing**: If bit 31 of `dst` is set (`dst < 0`), `dstZone = dst & 0x7FFFFFFF` targets all peers in that zone (geofenced emergency broadcasts & DTN sweeps).
- **Adaptive Routing (`PathSelector` + `PredictiveAiRouter`)**: Blends B.A.T.M.A.N. Transmission Quality (`TQ`), AOMDV disjoint multi-path scores, EWMA RSSI/RTT/loss, `RelayFairnessLedger` credit weights, and an online logistic model trained on `ACK`/timeout outcomes.
- **Spillover & Multi-Radio (`SpillRadio` + `TurboScheduler`)**: 5 priority queues (`SOS`, `VOICE`, `URGENT`, `NORMAL`, `BULK`), MTU frame coalescing, and automatic spillover from low-power BLE/LoRa radios to high-bandwidth Wi-Fi Direct / LAN TCP links.
- **Energy Cutoff (`GatewayManager`)**: Nodes below `lowBattery` (`0.20`) enter **Leaf Mode**, declining non-urgent relay floods and yielding gateway elections until `lowBattery + batteryHysteresis`.

---

## 3. Cryptographic & Privacy Layers

- **Post-Quantum Hybrid Handshake (`HybridKeyExchange`)**: Combines NIST FIPS-203 `ML-KEM-768` (`ek = 1184 B`, `ct = 1088 B`) with `X25519` (`32 B`), mixed via HKDF-SHA256 to seed `DoubleRatchetSession` root key `RK0`.
- **3-Hop Onion Envelope (`OnionRouter`)**: Packets prefixed with `ONIO` carry layered ephemeral X25519 + AES-GCM headers; each hop peels one layer without seeing sender or final plaintext.
- **Signed ContactCards & Revocation (`ContactCard`)**: Offline identity verification via `meshnet://card?v=1&uid=...&nid=...&z=...&ed=...&x=...&kem=...&ts=...&sig=...` URIs, symmetric 60-digit SHAKE128 Safety Numbers, and signed offline `RevocationList`.
- **Sybil Protection & DPI Masking**: `SybilGuard` requires leading zero bits on `Keccak` PoW hashes for `HELLO`/floods plus per-peer token-bucket rate limiting; `TrafficMasker` applies fixed-bucket obfuscation.

---

## 4. Application Layer Protocols

- **Visually-Lossless Media & FEC (`ImageShrinker` + `BulkMux`)**: Client scales images (`<=1280px`), binary-searches encoder quality targeting `SSIM >= 0.965` (stripping EXIF GPS/device tags), LZ4-compresses, and stripes `GF(2^8)` Cauchy Reed-Solomon parity shards.
- **Lost Phone Finder (`LostPhone`)**:
  - `OP_BEACON (0x01)`: Unlinkable 15-minute rotating ECDH slot public keys.
  - `OP_REPORT (0x02)`: Finder seals `(lat, lon, accuracy, time, ownFlag)` to the beacon key and relays via DTN.
  - `OP_CMD (0x03)`: ECDSA-signed owner commands (`CMD_RING=1`, `CMD_LOCK=2`, `CMD_WIPE=3`) with replay nonce defense.
  - **Anti-Stalking**: Alerts user if an unfamiliar peer beacon persists across `>= 3` time slots.

---

## 5. Internet Bridge (`server/mesh-bridge.js`)

| Method & Path | Purpose |
| --- | --- |
| `POST /send?to=ID&from=ID` | Relay binary 30B+ packet to an online node (`200 ok`, `404 offline`, `413 too big`) |
| `GET /inbox/ID?wait=20&zone=Z` | Long-poll binary frames formatted as repeated `[u16 BE len][packet]` |
| `GET /events/ID?zone=Z` | SSE stream pushing base64 packet availability events for web/Swift clients |
| `POST /presence?node=ID&zone=Z` | Refresh node online presence and zone registration |
| `GET /where?ids=1,2,3` or `?zone=Z` | Query online status & zone mapping |
| `GET /stats` | JSON cluster health metrics (`onlineNodes`, `queuedPackets`, `zones`) |

---

## Appendix A — kit-layer additions (link frames, side channels)

a port is correct when it reproduces them byte for byte. All integers are big-endian.

### A.1 Link-level frame (first byte decides)
| byte0 | meaning | body |
|---|---|---|
| 0 | PING | none |
| 1 | ZONE | zone int32 (>=0); also marks the link as usable |
| 2 | core packet (Packet.VERSION) | see section 2 |
| 3 | GOSSIP | n (1 byte, <=40), then n pairs of (node int32, zone int32) |
| 4 | PROBE | seq int32 (answer with PONG, same seq) |
| 5 | PONG | seq int32 |
| 6 | BCAST | kind (1) + payload; direct neighbours only, never relayed |

Receivers must ignore unknown or malformed frames silently. A neighbour that sends more than ~300 refused (rate-limited) packets in
10 s is dropped by the engine; the radio layer reconnects on its next scan.

### A.2 Core packet (30-byte header + payload)
`ver(1)=2 | type(4 bits low)+attempt(4 bits high) (1) | ttl(1) | prio(1) | msgId(8) | src(4) | dst(4) | srcZone(4) | dstZone(4) | len(2) | payload(len)`
Total length must equal 30 + len, else reject. Types: 1 DATA, 2 ACK, 3 HELLO, 4 PUBLISH, 5 LOOKUP, 6 LOOKUP_REPLY, 7 CHUNK, 8 VOICE, 9 GOSSIP, 10 DHT.
Relays see src/dst/zone (routing metadata is NOT hidden); payload is end-to-end encrypted.

### A.3 Payload crypto (kit layer)
* Text, files: Double Ratchet over P-256 identity keys, AES-GCM; first message carries the sender's key bundle.
* Voice: static-key AES-GCM (mode 1), no ratchet (frames may arrive out of order or be lost).
* Large files: split into chunks (type 7); each chunk is a separate E2EE message with an index, the receiver reassembles and acks.
* ContactCard: `"mesh1:" + base64url(version(1) idlen(1) id(idlen) pubkey(65, uncompressed P-256) signature)`. The signature is a
  domain-separated self-signature; a receiver pins the key on first sight and reports KEY_CONFLICT if the same id shows a different key.

### A.4 Side channels (optional, only between direct neighbours)
* BulkLink: a faster one-hop pipe for payloads that are already E2EE. If it fails, or no receipt arrives in time, the sender falls back to chunks.
* TcpBulk framing: magic 0x4D4E4255, then length, then bytes. Maximum 24 MiB.
* BulkMux: first byte is the channel: 1 = LARGE file, 2 = SPILL batch.
* SPILL batch: `count(4)` then `count` times `len(4) bytes`. Receivers validate every entry and reject the whole batch if any is malformed.
* Android Nearby Connections carries these as FILE payloads.
