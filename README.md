# Room relay

Zero-dependency Node (22+) server that pairs two clients in a room and forwards their messages verbatim. The clients speak the same JSON messages as the Android LAN duel (`hello`, `welcome`, `state`, `act`, `illegal`, `error`, `bye`); only the transport changes to WebSocket, which is the one thing a browser can open.

    npm start            # :47830, PORT=... to change
    npm test

## Protocol

- `GET /rooms?game=yugi` lists rooms waiting for a guest: `[{code, game, name}]`.
- `WS /room?role=host&game=yugi&name=Eros[&code=ABCD]` opens a room. The host receives `{"t":"room","code":"ABCD"}`, then `{"t":"peer","name":...}` when a guest joins.
- `WS /room?role=guest&game=yugi&name=Ana&code=ABCD` joins. Close codes: 4404 no such room, 4409 full or code taken, 4400 other game.
- Every text frame is relayed to the other peer. When either leaves, the other gets `{"t":"bye","reason":"peer-left"}` and the room closes.
- LAN discovery: send the UDP datagram `POC_RELAY_PROBE 1` to port 47831; the reply is `{"t":"poc-relay","v":1,"port":47830}` from the relay's address.

## Not done yet

Client side: a WebSocket transport in Android's `LanLobby`, the web and Godot clients, and rendering a remote duel (the host runs the native engine; web and Godot have no C++ core). Online hosting needs TLS (`wss`) and rate limits in front of this process.

## Public deployment

- Run behind a TLS-terminating proxy (Caddy, nginx) on port 443 and forward `/room` and `/rooms` to this server: the Android client treats port 443 as `wss://` / `https://` and verifies the certificate.
- Limits built in: 8 sockets per address, 120 frames per second per peer, 64 KB per frame, unjoined rooms expire after 10 minutes, idle joined rooms after 5.
- Nothing is stored: rooms live in memory and disappear on restart.
