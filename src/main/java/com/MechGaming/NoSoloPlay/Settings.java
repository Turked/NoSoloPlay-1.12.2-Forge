package com.MechGaming.NoSoloPlay;

import java.io.File;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

public final class Settings {
    private static final String CONFIG_VERSION = "1";
    private static final DateTimeFormatter RESET_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private final Configuration config;
    private final Property enabledProperty, limitedPlayProperty, secondsProperty;
    private boolean enabled, limitedPlay;
    private long allowanceNanos;
    public final boolean enforceOnLAN, operatorBypass, showSoloCountdown;
    public final int minimumPlayers, countdownWarningSeconds;
    public final long graceNanos;
    public final LocalTime resetTime;
    public final ZoneId resetZone;

    private Settings(Configuration config) {
        this.config = config;
        enabledProperty = config.get("general", "enabled", true, "Enable NoSoloPlay on eligible servers.");
        enabled = enabledProperty.getBoolean();
        minimumPlayers = config.getInt("minimumPlayers", "general", 2, 1, 10000,
            "Number of connected players required for unrestricted play. Waiting players count.");
        Property lan = config.get("general", "enforceOnLAN", true,
            "Enforce the requirement when an integrated server is opened to LAN. Private single-player is unaffected.");
        if (config.getLoadedConfigVersion() == null) {
            // The previous unversioned config wrote false by default.
            lan.set(true);
        }
        enforceOnLAN = lan.getBoolean();
        operatorBypass = config.getBoolean("operatorBypass", "general", false,
            "Let server operators (and the LAN host) play without waiting or using solo time.");
        graceNanos = TimeUnit.SECONDS.toNanos(config.getInt("disconnectGracePeriodSeconds", "general", 0, 0, 300,
            "Keep existing multiplayer players active for this many seconds after the population falls below the minimum. New arrivals still wait."));
        limitedPlayProperty = config.get("solo", "allowSoloPlay", false, "Offer a daily solo-play allowance.");
        limitedPlay = limitedPlayProperty.getBoolean();
        int minutes = config.getInt("dailySoloMinutes", "solo", 60, 0, 1440,
            "Solo minutes per player per reset period when dailySoloSeconds is -1.");
        secondsProperty = config.get("solo", "dailySoloSeconds", -1,
            "Exact daily solo seconds. -1 uses dailySoloMinutes, and zero gives no allowance.", -1, 86400);
        int seconds = Math.max(-1, Math.min(86400, secondsProperty.getInt(-1)));
        if (secondsProperty.getInt(-1) != seconds) {
            secondsProperty.set(seconds);
        }
        allowanceNanos = TimeUnit.SECONDS.toNanos(seconds == -1 ? minutes * 60L : seconds);
        Property time = config.get("solo", "dailyResetTime", "00:00",
            "Local daily reset time in 24-hour HH:mm format. A time in a daylight-saving gap moves forward by the gap.");
        LocalTime parsedTime;
        try {
            String value = time.getString().trim();
            parsedTime = LocalTime.parse(value, RESET_FORMAT);
            if (!value.equals(parsedTime.format(RESET_FORMAT))) {
                throw new DateTimeException("Expected HH:mm");
            }
        } catch (DateTimeException invalid) {
            NoSoloPlay.LOG.warn("Invalid dailyResetTime '{}'. Using 00:00.", time.getString());
            parsedTime = LocalTime.MIDNIGHT;
            time.set("00:00");
        }
        resetTime = parsedTime;
        Property zone = config.get("solo", "resetTimezone", "America/New_York",
            "IANA time zone ID for daily resets, such as America/New_York or UTC.");
        ZoneId parsedZone;
        try {
            parsedZone = ZoneId.of(zone.getString().trim());
        } catch (DateTimeException invalid) {
            NoSoloPlay.LOG.warn("Invalid resetTimezone '{}'. Using America/New_York.", zone.getString());
            parsedZone = ZoneId.of("America/New_York");
            zone.set(parsedZone.getId());
        }
        resetZone = parsedZone;
        showSoloCountdown = config.getBoolean("showSoloCountdown", "interface", true,
            "Show the solo-play time remaining in the upper-right HUD.");
        countdownWarningSeconds = config.getInt("countdownWarningSeconds", "interface", 60, 0, 86400,
            "Show a chat warning once per solo session at this many seconds remaining. Zero disables the warning.");
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean offersSoloPlay() {
        return limitedPlay && allowanceNanos > 0;
    }

    public long getAllowanceNanos() {
        return allowanceNanos;
    }

    public void setEnabled(boolean value) {
        enabled = value;
        enabledProperty.set(value);
        config.save();
    }

    public void setLimitedPlay(boolean value) {
        limitedPlay = value;
        limitedPlayProperty.set(value);
        config.save();
    }

    public void setSoloSeconds(int seconds) {
        allowanceNanos = TimeUnit.SECONDS.toNanos(seconds);
        secondsProperty.set(seconds);
        config.save();
    }

    public static Settings load(File file) {
        Configuration config = new Configuration(file, CONFIG_VERSION);
        Settings settings = new Settings(config);
        if (config.hasChanged() || !CONFIG_VERSION.equals(config.getLoadedConfigVersion())) {
            config.save();
        }
        return settings;
    }
}
