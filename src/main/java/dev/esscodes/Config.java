package dev.esscodes;

import java.util.ArrayList;
import java.util.List;

/** All user settings. Saved to config/esscodes/config.json. Never commit this file: it holds your bot token. */
public class Config {
    // ---- Look ----
    public int theme = 0;

    // ---- Discord tab ----
    public String botToken = "";
    public String userId = "";
    public String channelId = "";
    public boolean pingUserOnPost = false;

    // ---- Code finding / redeeming ----
    /** {code} is replaced with the code. Leading slash optional. */
    public String redeemCommand = "redeem {code}";
    /** Lowercase fragments. If a chat reply contains one of these, the code is marked INVALID. Checked first. */
    public List<String> failPhrases = new ArrayList<>(List.of("invalid", "expired", "already", "not a valid", "unknown", "doesn't exist", "does not exist", "max uses"));
    /** Lowercase fragments. If a chat reply contains one of these, the code is marked WORKING. */
    public List<String> successPhrases = new ArrayList<>(List.of("redeemed", "success", "you received", "you have received", "claimed"));
    /** Chat messages are only scanned for codes if they contain one of these (lowercase). */
    public List<String> chatTriggerWords = new ArrayList<>(List.of("code"));
    /** What a code looks like. Default: 5-20 chars of A-Z / 0-9. */
    public String codeRegex = "\\b[A-Z0-9]{5,20}\\b";
    /** Pages / raw text URLs / JSON feeds that list codes. Polled every pollMinutes. */
    public List<String> sourceUrls = new ArrayList<>();
    public int pollMinutes = 5;
    public boolean autoRedeem = true;
    public int redeemDelaySeconds = 4;
    public int replyTimeoutSeconds = 8;

    // ---- Balance tracker ----
    public boolean balEnabled = true;
    public String balCommand = "bal";
    /** Group 1 must be the number. */
    public String balRegex = "\\$([0-9][0-9,]*(?:\\.[0-9]+)?)";
    public int balIntervalSeconds = 30;
    public boolean hideBalReply = true;
    public double goal = 50000;

    // ---- Combo tracker ----
    public int comboTimeoutMs = 3000;

    // ---- Auction house scanner ----
    /** A container screen whose title contains this (any case) is treated as the /ah menu. */
    public String ahTitle = "auction";
    /** Run against each lore line. Group 1 = price, k/m/b suffixes are understood. */
    public String ahPriceRegex = "(?i)(?:price|cost|bin|buy)[^0-9$]*\\$?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?[kmb]?)";
    public String ahSellerRegex = "(?i)(?:seller|listed by|owner)\\W+([A-Za-z0-9_]{3,16})";
    public String ahTimeRegex = "(?i)(?:expires?(?: in)?|ends?(?: in)?|time left)\\W+(.+)";
    public List<String> watchlist = new ArrayList<>();
    /** Tint listings in the /ah menu green (cheap) or red (pricey) compared to the item's usual price. */
    public boolean ahOverlay = true;
    /** Add "Worth: $x" (from recorded /ah prices) to item tooltips. */
    public boolean showWorth = true;
    /** Listings within this many % of the usual price are left untinted. */
    public int ahOverlayMinPct = 3;

    // ---- Team ----
    public List<String> teammates = new ArrayList<>();
    /** {name} is replaced with the teammate's name. */
    public String teamBalCommand = "bal {name}";
    /** Every teammate gets checked once per this many seconds. */
    public int teamIntervalSeconds = 60;
    public boolean teamIncludeMe = true;
    /** Only accept a reply as a teammate's balance if it contains their name. Stops it clashing with your own /bal. */
    public boolean teamRequireName = true;

    // ---- Bank helper ----
    public String bankTitle = "bank";
    /** Exact title of a menu you marked with the "Bank helper" button. Used when the title doesn't contain bankTitle. */
    public String bankScreenTitle = "";
    public int coinsPerBag = 64;
    /** Items in your inventory whose name contains this count as bags. */
    public String bagName = "bag";
    /** Searched in the bank menu's item names and lore. Group 1 = coins in the bank. */
    public String bankCoinsRegex = "(?i)([0-9][0-9,]*)\\s*coins";
    /** Slot clicked once per bag (counted from 0, top-left of the bank menu). */
    public int bankMakeSlot = 22;
    /** Slot clicked to open a bag when deconverting. -1 = use the anvil (found automatically). */
    public int bankDeconvertSlot = -1;
    /** Mouse button used on each slot: 0 = left click, 1 = right click. Set automatically when you use "Set make/deconvert slot". */
    public int bankMakeButton = 0;
    public int bankDeconvertButton = 0;
    /** Making a bag = click the red wool (left click), wait a tick, then click the anvil (right click). -1 = find the slot automatically. */
    public int bankWoolSlot = -1;
    public int bankWoolButton = 0;
    public int bankAnvilSlot = -1;
    public int bankAnvilButton = 1;
    /** Ticks to wait between the wool click and the anvil click. */
    public int bankStepTicks = 1;
    /** If set, used instead of clicking. {bags} and {coins} are filled in. Sent once for the whole amount. */
    public String bankMakeCommand = "";
    public String bankDeconvertCommand = "";
    /** 0 Safe, 1 Fast, 2 Turbo, 3 Max. */
    public int bankSpeed = 1;
    /** Reopen the bank with /bank if the menu closes in the middle of a run (up to 3 times). */
    public boolean bankAutoReopen = true;
    /** Bumped when the bank defaults change, so old saved configs get the new ones once. */
    public int bankLayoutV = 2;

    private static Config instance;

    public static Config get() {
        if (instance == null) {
            instance = Store.load("config.json", Config.class, new Config());
            if (instance.bankLayoutV < 2) { // old saves: deconvert = left click the anvil, like Pyra Insights
                instance.bankLayoutV = 2;
                instance.bankDeconvertSlot = -1;
                instance.bankDeconvertButton = 0;
                instance.bankAutoReopen = true;
                Store.save("config.json", instance);
            }
        }
        return instance;
    }

    public static void save() {
        Store.save("config.json", get());
    }
}
