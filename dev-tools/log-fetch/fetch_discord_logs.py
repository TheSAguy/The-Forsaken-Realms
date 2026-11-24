#!/usr/bin/env python3
"""Fetch player log zips from a private Discord channel into the LOG folder.

Round 1100. Standard library only. Reads a bot token from a file at run time
and sends it only as the Authorization header to discord.com/api/v10. The
token is never printed, logged or written anywhere.

Config (outside the repo, JSON):
  {
    "token_file": "C:\\CLAUDE\\PROJECTS\\TFR1\\secrets\\discord_log_bot_token.txt",
    "log_dir":    "C:\\Users\\User\\Pictures\\Screenshots\\LOG",
    "ledger":     "C:\\CLAUDE\\PROJECTS\\TFR1\\notes\\discord-fetch-ledger.json",
    "channels": [ {"name": "tfr1-logs", "id": "...", "prefixes": ["tfr1-"]} ]
  }

Usage:
  python fetch_discord_logs.py [--config PATH] [--dry-run] [--since YYYY-MM-DD]

Zips are never opened or extracted: they are untrusted player data.
"""
import argparse
import datetime as dt
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://discord.com/api/v10"
DEFAULT_CONFIG = r"C:\CLAUDE\PROJECTS\TFR1\notes\discord-fetch.json"
ALLOWED_HOSTS = {"cdn.discordapp.com", "media.discordapp.net"}
USER_AGENT = "DiscordBot (https://example.invalid, 1.0) tfr-log-fetch"
DISCORD_EPOCH_MS = 1420070400000
NAME_SAFE = re.compile(r"^[A-Za-z0-9._-]+$")


class FetchError(Exception):
    """Carries a safe, token-free message."""


def read_token(path):
    try:
        with open(path, "r", encoding="utf-8") as f:
            tok = f.read().strip()
    except OSError as e:
        raise FetchError("cannot read token file (%s)" % type(e).__name__)
    if not tok:
        raise FetchError("token file is empty")
    return tok


def describe_http_error(e):
    """Status plus Discord's own code/message; never request headers."""
    code = msg = None
    try:
        body = json.loads(e.read().decode("utf-8", "replace"))
        code, msg = body.get("code"), body.get("message")
    except Exception:
        pass
    return "HTTP %s (Discord code %s: %s)" % (e.code, code, msg)


def api_get(path, token, params=None):
    url = API + path
    if params:
        url += "?" + urllib.parse.urlencode(params)
    for attempt in range(6):
        req = urllib.request.Request(url, headers={
            "Authorization": "Bot " + token,
            "User-Agent": USER_AGENT,
        })
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                return json.loads(r.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            if e.code == 429:
                wait = 1.0
                try:
                    wait = float(json.loads(e.read().decode("utf-8")).get("retry_after", 1.0))
                except Exception:
                    pass
                print("  rate limited, waiting %.2fs" % wait)
                time.sleep(wait + 0.25)
                continue
            raise FetchError(describe_http_error(e)) from None
        except urllib.error.URLError as e:
            raise FetchError("network error: %s" % getattr(e, "reason", type(e).__name__)) from None
    raise FetchError("gave up after repeated 429s")


def snowflake_for_date(day):
    ms = int(dt.datetime(day.year, day.month, day.day, tzinfo=dt.timezone.utc).timestamp() * 1000)
    return (ms - DISCORD_EPOCH_MS) << 22


def iter_messages(channel_id, token, since_id=None):
    before = None
    while True:
        params = {"limit": 100}
        if before:
            params["before"] = before
        page = api_get("/channels/%s/messages" % channel_id, token, params)
        if not page:
            return
        for m in page:
            if since_id is not None and int(m["id"]) < since_id:
                return
            yield m
        before = page[-1]["id"]
        if len(page) < 100:
            return


def load_ledger(path):
    if os.path.exists(path):
        with open(path, "r", encoding="utf-8") as f:
            return json.load(f)
    return {"fetched": []}


def save_ledger(path, ledger):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8", newline="\n") as f:
        json.dump(ledger, f, indent=2)
        f.write("\n")
    os.replace(tmp, path)


def download(url, dest, expected_size):
    host = urllib.parse.urlparse(url).hostname or ""
    if urllib.parse.urlparse(url).scheme != "https" or host not in ALLOWED_HOSTS:
        raise FetchError("refused attachment host %r" % host)
    part = dest + ".part"
    if os.path.exists(part):
        raise FetchError("stale %s exists; remove it by hand" % os.path.basename(part))
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(req, timeout=120) as r, open(part, "xb") as out:
            while True:
                chunk = r.read(65536)
                if not chunk:
                    break
                out.write(chunk)
    except urllib.error.HTTPError as e:
        if os.path.exists(part):
            os.remove(part)
        raise FetchError("download HTTP %s" % e.code) from None
    got = os.path.getsize(part)
    if got != expected_size:
        os.remove(part)
        raise FetchError("size mismatch (got %d, expected %d)" % (got, expected_size))
    if os.path.exists(dest):
        os.remove(part)
        raise FetchError("%s appeared during download; left untouched" % os.path.basename(dest))
    os.rename(part, dest)


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--config", default=DEFAULT_CONFIG)
    ap.add_argument("--dry-run", action="store_true", help="list what would be fetched; download nothing")
    ap.add_argument("--since", help="only messages on or after YYYY-MM-DD (UTC)")
    args = ap.parse_args()

    with open(args.config, "r", encoding="utf-8") as f:
        cfg = json.load(f)
    log_dir = cfg["log_dir"]
    ledger_path = cfg["ledger"]
    since_id = None
    if args.since:
        since_id = snowflake_for_date(dt.date.fromisoformat(args.since))

    if not os.path.isdir(log_dir):
        print("LOG folder missing: %s" % log_dir)
        return 2

    ledger = load_ledger(ledger_path)
    seen = {(e["message_id"], e["filename"]) for e in ledger["fetched"]}
    seen_names = {e["filename"] for e in ledger["fetched"]}

    try:
        token = read_token(cfg["token_file"])
    except FetchError as e:
        print("ERROR: %s" % e)
        return 2

    totals = {"fetched": 0, "would_fetch": 0, "ledger": 0, "present": 0, "failed": 0, "bytes": 0}
    for ch in cfg["channels"]:
        prefixes = tuple(ch.get("prefixes", ["tfr1-"]))
        print("Channel %s:" % ch.get("name", "?"))
        try:
            msgs = list(iter_messages(ch["id"], token, since_id))
        except FetchError as e:
            print("ERROR reading channel: %s" % e)
            if "401" in str(e):
                print("  -> the bot token was rejected (reset it in the Developer Portal).")
            elif "403" in str(e) or "50001" in str(e):
                print("  -> missing access: the bot needs View Channel + Read Message History on this channel.")
            return 3
        print("  %d messages scanned" % len(msgs))
        for m in reversed(msgs):  # oldest first
            for a in m.get("attachments", []):
                name = a.get("filename", "")
                if not (name.startswith(prefixes) and name.lower().endswith(".zip")):
                    continue
                if not NAME_SAFE.match(name):
                    print("  SKIP  %s (unsafe name)" % name)
                    continue
                size = int(a.get("size", -1))
                dest = os.path.join(log_dir, name)
                if (m["id"], name) in seen or name in seen_names:
                    totals["ledger"] += 1
                    continue
                if os.path.exists(dest):
                    if os.path.getsize(dest) == size:
                        print("  SKIP  %s %d bytes (already in LOG)" % (name, size))
                        totals["present"] += 1
                    else:
                        print("  SKIP  %s (a different file with this name is in LOG; left alone)" % name)
                        totals["failed"] += 1
                    continue
                if args.dry_run:
                    print("  WOULD %s %d bytes" % (name, size))
                    totals["would_fetch"] += 1
                    continue
                try:
                    download(a.get("url", ""), dest, size)
                except FetchError as e:
                    print("  FAIL  %s: %s" % (name, e))
                    totals["failed"] += 1
                    continue
                print("  GOT   %s %d bytes" % (name, size))
                totals["fetched"] += 1
                totals["bytes"] += size
                entry = {"message_id": m["id"], "filename": name, "size": size,
                         "fetched": dt.datetime.now().astimezone().isoformat(timespec="seconds")}
                ledger["fetched"].append(entry)
                seen.add((m["id"], name))
                seen_names.add(name)
                save_ledger(ledger_path, ledger)

    if args.dry_run:
        print("Total: %d would be fetched, %d already in ledger, %d already in LOG, %d problems"
              % (totals["would_fetch"], totals["ledger"], totals["present"], totals["failed"]))
    else:
        print("Total: %d fetched (%d bytes), %d already in ledger, %d already in LOG, %d problems"
              % (totals["fetched"], totals["bytes"], totals["ledger"], totals["present"], totals["failed"]))
    return 1 if totals["failed"] else 0


if __name__ == "__main__":
    sys.exit(main())
