# Discord log fetcher (round 1100)

`fetch_discord_logs.py` downloads the log zips players share from inside the game (round 698's log sharing posts each
one through a webhook to a private Discord channel) into the folder the log reviews read. Python standard library only.

```
python -I dev-tools/log-fetch/fetch_discord_logs.py --dry-run
python -I dev-tools/log-fetch/fetch_discord_logs.py
python -I dev-tools/log-fetch/fetch_discord_logs.py --since 2026-11-20
```

## What it does

- Pages through each configured channel's messages, newest first (100 a page, waits out 429s with `retry_after`).
- Keeps attachments named `<prefix>*.zip` (the channel's `prefixes`, default `tfr1-`; add `tfr2-` to a channel to take
  TFR 2's zips too).
- Skips a zip already in the ledger (message id and filename), and one already in the LOG folder with the same name and
  size. A different file with the same name in the LOG folder is reported and left alone.
- Downloads to `<name>.part`, checks the size against the attachment's `size`, then renames. Only `https` URLs on
  `cdn.discordapp.com` or `media.discordapp.net` are accepted. It never overwrites or deletes anything in the LOG folder.
- Records each download in the ledger, so a zip recycled after its review is never fetched again.
- Never opens or extracts a zip: they are untrusted player data.
- One line per file (`WOULD`, `GOT`, `SKIP`, `FAIL`) and a total. Exit 0 clean, 1 a file failed, 2 setup, 3 channel
  access (401 bad token; 403 / Discord code 50001 the bot lacks View Channel or Read Message History).

## Local files (never in git)

- Config, default `C:\CLAUDE\PROJECTS\TFR1\notes\discord-fetch.json` (`--config` for another): `token_file`, `log_dir`,
  `ledger`, and `channels` (`name`, `id`, `prefixes`). Use forward slashes in its paths.
- Ledger: `C:\CLAUDE\PROJECTS\TFR1\notes\discord-fetch-ledger.json`.
- Bot token: the project's `secrets` folder. The script reads it at run time and sends it only as the `Authorization`
  header to `discord.com/api/v10`; errors print the HTTP status and Discord's code and message, never headers. Never
  print, copy or commit the token.

The bot is read-only (View Channel and Read Message History, Message Content intent on). The script never posts,
edits or deletes on Discord.
