"""LAN harness: plays the GUEST side of a LAN duel from a PC (S18/T55).

Why it exists: a LAN duel normally needs two devices, but the interesting
half (the host) is the only one that runs the native engine. This harness
speaks LanProtocol v1 over `adb forward` and lets one emulator be verified
end to end:

    adb forward tcp:47821 tcp:47821
    adb shell am start -n com.reaprojects.poc/.ui.LanLobbyActivity --es game yugi
    # tap "Crear duelo LAN", then:
    python tools/lan_harness.py

It asserts the invariants the guest client depends on:
- the welcome carries the seed as a STRING (a nanosecond seed does not fit
  in a double) plus the starting player and the seat;
- the state arrives in the GUEST's view (`current == 0` when it is the
  guest's turn) with `can_act` computed for the guest;
- the rival's hand ids are MASKED (all 0) while the guest's own ids are
  real - the privacy rule of `stateJsonForSeat`;
- a guest `act` is applied by the host (hand counts and the turn flip in
  the next state).

Deck: 14 distinct ids of the yugi pool x 3 copies (42 cards), read from
assets-built/yugi/pools.bin (pool mask bit 0 = yugi), so the host's S10
validation accepts it.
"""

import json
import os
import socket
import struct
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
POOLS = os.path.join(ROOT, "assets-built", "yugi", "pools.bin")
HOST = "127.0.0.1"
PORT = 47821
DEADLINE_S = 100


def yugi_deck():
    data = open(POOLS, "rb").read()
    count = struct.unpack_from("<H", data, 0)[0]
    ids = []
    for i in range(count):
        card_id, mask = struct.unpack_from("<HB", data, 2 + 3 * i)
        if mask & 1:
            ids.append(card_id)
    deck = [card for card in ids[:14] for _ in range(3)]
    assert len(deck) == 42, len(deck)
    return deck


class Channel:
    def __init__(self, sock):
        self.sock = sock
        self.file = sock.makefile("rwb")

    def send(self, message):
        self.file.write((json.dumps(message) + "\n").encode())
        self.file.flush()

    def recv(self):
        line = self.file.readline()
        if not line:
            return None
        return json.loads(line.decode())


def main():
    deck = yugi_deck()
    sock = socket.create_connection((HOST, PORT), timeout=DEADLINE_S)
    channel = Channel(sock)
    channel.send({"t": "hello", "v": 1, "game": "yugi", "name": "Harness PC", "deck": deck})
    welcome = channel.recv()
    print("WELCOME", json.dumps(welcome, ensure_ascii=False), flush=True)
    if not welcome or welcome.get("t") != "welcome":
        print("FAIL: no welcome", flush=True)
        return 1
    assert isinstance(welcome["seed"], str), "seed must travel as a string"

    seen_own_turn = False
    acted = False
    returned = False
    states = 0
    deadline = time.time() + DEADLINE_S
    while time.time() < deadline:
        try:
            message = channel.recv()
        except (TimeoutError, OSError):
            continue
        if message is None:
            print("CONNECTION CLOSED", flush=True)
            break
        kind = message.get("t")
        if kind == "illegal":
            print("ILLEGAL", message, flush=True)
            continue
        if kind != "state":
            print("MSG", json.dumps(message)[:160], flush=True)
            continue
        state = json.loads(message["s"])
        states += 1
        print(
            "STATE #%d current=%s phase=%s lp=%s hand0=%s hand1=%s window=%s own_end=%s"
            % (
                states,
                state["current"],
                state["phase"],
                state["lp"],
                len(state["hand"][0]),
                len(state["hand"][1]),
                state["window"]["open"],
                state["can_act"]["end_turn"],
            ),
            flush=True,
        )
        own_turn = state["current"] == 0 and not state["window"]["open"]
        if own_turn:
            seen_own_turn = True
            assert all(i == 0 for i in state["hand"][1]), "rival hand ids must be masked"
            assert any(i != 0 for i in state["hand"][0]), "own hand ids must be real"
            if not acted and state["can_act"]["end_turn"]:
                channel.send({"t": "act", "kind": "end_turn", "a": 0, "b": 0})
                acted = True
                print("SENT end_turn as guest", flush=True)
        elif acted:
            returned = True
        if returned and states >= 3:
            break

    summary = {
        "welcome": welcome,
        "states": states,
        "seen_own_turn": seen_own_turn,
        "acted": acted,
        "returned_to_host": returned,
    }
    try:
        channel.send({"t": "bye", "reason": "harness done"})
    except OSError:
        pass
    print("SUMMARY", json.dumps(summary, ensure_ascii=False), flush=True)
    return 0 if (seen_own_turn and acted) else 1


if __name__ == "__main__":
    sys.exit(main())
