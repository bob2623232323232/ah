# Ess Codes (Fabric 1.21.11, client mod)

Finds new codes, tests each one in-game, and posts **only the ones that work** to a Discord channel through your bot.
Also has a balance tracker (graph + stat cards) and a hit-combo tracker, in one dark/orange panel.

Open the panel with **Right Shift** (rebind in Controls > Misc).

## Tabs
- **Balance** - runs `/bal` on a timer, hides the reply, graphs history (1H / 6H / 24H / 7D / 30D / ALL), Today / Session / Last hour, goal ring.
- **Codes** - every code found, with status (working / invalid / unknown / queued). Add a code by hand and press Test.
- **Combo** - current combo, best, total hits, hits per second, recent combos.
- **Discord** - bot token, your Discord ID, channel ID, test message.
- **Settings** - redeem command, reply phrases, code regex, source URLs, intervals, toggles.

- **Auctions** - price history per item. In the `/ah` menu, listings under the usual price get a green box, listings over it a red box.
- **Bank helper** - panel beside the bank menu: coins -> bags and back. Pipelined clicks (Safe / Fast / Turbo / Max), every bag confirmed from your inventory, auto-slow and retry on a stall, reopens `/bank` if it closes, shows rate and ETA. Make = red wool then anvil (right click); deconvert = anvil then green wool.

## How codes work
1. **Found** from chat lines containing a trigger word (default `code`) and/or from URLs you list in Settings.
2. **Tested** by running your redeem command (default `/redeem {code}`) one at a time with a delay.
3. The chat reply decides the result: contains an "invalid" phrase -> invalid, contains a "working" phrase -> working, nothing recognizable -> unknown.
4. Only **working** codes are posted to Discord.

Set the redeem command and the reply phrases to match your server in **Settings**. Defaults are guesses.

## Discord setup
1. https://discord.com/developers > New Application > Bot > Reset Token (copy it).
2. Invite the bot to your server (OAuth2 > URL Generator > `bot`, permissions: Send Messages, Embed Links).
3. Discord > Settings > Advanced > Developer Mode. Right-click the channel / yourself > Copy ID.
4. Paste token, your ID and the channel ID in the Discord tab, press **Send test message**.

The bot only needs to post, so it does not need to be "online" on a host. Your token is saved in `config/esscodes/config.json` on your PC. Never upload that file or share the token.

## Build
GitHub builds it for you: push this folder, open the **Actions** tab, download the `ess-codes` artifact.
Locally: install Java 21 + Gradle 9, then `gradle build`. The jar is in `build/libs/`.

## Notes
- Client-side only. Needs Fabric API.
- Use it only where the server allows automated redeeming. Some servers ban macros or auto-commands.
