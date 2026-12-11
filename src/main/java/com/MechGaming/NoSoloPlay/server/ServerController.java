package com.MechGaming.NoSoloPlay.server;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.command.CommandException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.SoundEvents;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.CPacketClientStatus;
import net.minecraft.network.play.server.SPacketSoundEffect;
import net.minecraft.network.play.server.SPacketUpdateHealth;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import com.MechGaming.NoSoloPlay.Network;
import com.MechGaming.NoSoloPlay.NoSoloPlay;
import com.MechGaming.NoSoloPlay.Settings;

import static com.MechGaming.NoSoloPlay.Network.OPEN;
import static com.MechGaming.NoSoloPlay.Network.SOLO;
import static com.MechGaming.NoSoloPlay.Network.WAIT;

public final class ServerController {
    private static final long SOUND_WARNING = TimeUnit.MINUTES.toNanos(5);
    private static final long COMBAT_GRACE = TimeUnit.SECONDS.toNanos(10);
    private static final long SYNC_INTERVAL = TimeUnit.SECONDS.toNanos(1);
    private static final String PACKET_GATE = "nosoloplay_waiting";
    private static ServerController current;

    private final Settings settings;
    private final MinecraftServer server;
    private final AllowanceStore allowances;
    private final Map<NetHandlerPlayServer, Session> sessions = new HashMap<>();
    private final Map<UUID, Long> lastCombat = new HashMap<>();
    private int connected;

    public ServerController(Settings settings, MinecraftServer server) {
        this.settings = settings;
        this.server = server;
        this.allowances = new AllowanceStore(server.getWorld(0).getSaveHandler().getWorldDirectory()
            .toPath().resolve("nosoloplay"), settings.resetZone, settings.resetTime, settings.getAllowanceNanos());
        current = this;
    }

    public void stop() {
        Instant wall = Instant.now();
        long now = System.nanoTime();
        for (Session session : sessions.values()) {
            if (session.mode == SOLO) {
                charge(session, wall, now, false);
            }
            setMode(session, OPEN);
        }
        sessions.clear();
        lastCombat.clear();
        current = null;
    }

    @SubscribeEvent
    public void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        if (player.getServer() != server) {
            return;
        }
        Session session = new Session(player.connection);
        sessions.put(player.connection, session);
        // Forge handles its registered channels before the waiting gate sees vanilla play packets.
        player.connection.netManager.channel().pipeline().addBefore("packet_handler", PACKET_GATE, session.gate);
        refresh();
    }

    @SubscribeEvent
    public void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) {
            return;
        }
        Session session = sessions.remove(((EntityPlayerMP) event.player).connection);
        if (session == null) {
            return;
        }
        if (session.mode == SOLO) {
            settleAtDisconnect(session, Instant.now(), System.nanoTime());
        }
        refresh();
    }

    @SubscribeEvent
    public void respawned(PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP && sessions.containsKey(((EntityPlayerMP) event.player).connection)) {
            refresh();
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            refresh();
        } else {
            for (Session session : sessions.values()) {
                if (session.anchor != null) {
                    session.anchor.hold();
                }
            }
        }
    }

    public static void requestSolo(NetHandlerPlayServer connection) {
        if (current != null) {
            current.startSolo(connection);
        }
    }

    private void startSolo(NetHandlerPlayServer connection) {
        refresh();
        Session session = sessions.get(connection);
        if (session == null || session.mode != WAIT || session.account == null || session.storageUnavailable
                || session.anchor == null || !settings.offersSoloPlay() || !connection.netManager.isChannelOpen()) {
            return;
        }
        Instant wall = Instant.now();
        long now = System.nanoTime();
        if (beginSolo(session, wall, now)) {
            session.warned = false;
            if (!session.account.period().equals(session.soundPeriod)) {
                session.soundPeriod = session.account.period();
                session.soundArmed = session.account.remaining() == settings.getAllowanceNanos();
            }
            setMode(session, SOLO);
            warnIfNeeded(session);
        }
        sync(session, wall, now);
    }

    private boolean beginSolo(Session session, Instant wall, long now) {
        try {
            return !session.storageUnavailable && session.account.begin(wall, now);
        } catch (IOException error) {
            storageFailed(session, error);
            return false;
        }
    }

    void setEnforcement(boolean enabled) {
        settings.setEnabled(enabled);
        refresh(true);
    }

    void setLimitedPlay(boolean enabled) {
        settings.setLimitedPlay(enabled);
        refresh(true);
    }

    void setSoloSeconds(int seconds) throws CommandException {
        refresh();
        Instant wall = Instant.now();
        long now = System.nanoTime();
        for (Session session : sessions.values()) {
            if (session.mode == SOLO) {
                charge(session, wall, now, false);
            } else if (session.account != null) {
                waitingBalance(session, wall);
            }
        }
        try {
            allowances.setLimit(TimeUnit.SECONDS.toNanos(seconds));
            settings.setSoloSeconds(seconds);
        } catch (IOException error) {
            NoSoloPlay.LOG.error("Could not save solo allowance maximum", error);
            throw new CommandException("nosoloplay.command.timer.failed");
        } finally {
            for (Session session : sessions.values()) {
                if (session.mode == SOLO && !beginSolo(session, wall, now)) {
                    endSolo(session, now);
                }
            }
            refresh(true);
        }
    }

    boolean refill(EntityPlayerMP player) {
        Session session = sessions.get(player.connection);
        if (session == null || !player.connection.netManager.isChannelOpen()) {
            return false;
        }
        Instant wall = Instant.now();
        long now = System.nanoTime();
        try {
            if (session.account == null) {
                session.account = allowances.load(player.getUniqueID(), wall);
            }
            session.account.refill(wall, now, session.mode == SOLO);
            session.storageUnavailable = false;
            if (session.account.remaining() > SOUND_WARNING) {
                session.soundArmed = true;
            }
            if (session.account.remaining() > TimeUnit.SECONDS.toNanos(settings.countdownWarningSeconds)) {
                session.warned = false;
            }
            sync(session, wall, now);
            return !session.storageUnavailable;
        } catch (IOException error) {
            storageFailed(session, error);
            if (session.mode == SOLO) {
                endSolo(session, now);
            }
            sync(session, wall, now);
            return false;
        }
    }

    private void refresh() {
        refresh(false);
    }

    private void refresh(boolean forceSync) {
        boolean active = settings.isEnabled()
            && (server.isDedicatedServer() || (settings.enforceOnLAN && NoSoloPlay.proxy.isPublicLan(server)));
        connected = (int) sessions.keySet().stream().filter(connection -> connection.netManager.isChannelOpen()).count();
        Instant wall = Instant.now();
        long now = System.nanoTime();
        lastCombat.values().removeIf(lastHit -> now - lastHit >= COMBAT_GRACE);
        for (Session session : sessions.values()) {
            EntityPlayerMP player = session.connection.player;
            if (!session.connection.netManager.isChannelOpen()) {
                if (session.mode == SOLO) {
                    settleAtDisconnect(session, wall, now);
                    setMode(session, OPEN);
                }
                continue;
            }
            boolean bypass = settings.operatorBypass && (server.getPlayerList().getOppedPlayers().getEntry(player.getGameProfile()) != null
                || (!server.isDedicatedServer() && player.getName().equals(server.getServerOwner())));
            boolean multiplayer = !active || bypass || connected >= settings.minimumPlayers;
            if (multiplayer) {
                if (session.mode == SOLO) {
                    charge(session, wall, now, false);
                }
                session.wasMultiplayer = active && !bypass;
                session.inGrace = false;
                setMode(session, OPEN);
            } else if (session.mode == SOLO) {
                if (!charge(session, wall, now, settings.offersSoloPlay())) {
                    endSolo(session, now);
                }
            } else {
                if (session.wasMultiplayer) {
                    applyGrace(session, Math.max(settings.graceNanos, combatRemaining(session, now)), now);
                    session.wasMultiplayer = false;
                } else if (session.firstEvaluation) {
                    applyGrace(session, combatRemaining(session, now), now);
                }
                session.inGrace = session.inGrace && session.graceUntil - now > 0;
                setMode(session, session.inGrace ? OPEN : WAIT);
            }
            if (session.mode == WAIT && session.account == null && settings.offersSoloPlay() && !session.storageUnavailable) {
                try {
                    session.account = allowances.load(player.getUniqueID(), wall);
                } catch (IOException error) {
                    storageFailed(session, error);
                }
            }
            if (forceSync || session.mode != session.sentMode || (session.mode == WAIT && connected != session.sentConnected)
                    || (session.mode != OPEN && now - session.lastSync >= SYNC_INTERVAL)) {
                sync(session, wall, now);
            }
            session.firstEvaluation = false;
            warnIfNeeded(session);
        }
    }

    private void endSolo(Session session, long now) {
        applyGrace(session, combatRemaining(session, now), now);
        setMode(session, session.inGrace ? OPEN : WAIT);
    }

    private void applyGrace(Session session, long duration, long now) {
        session.inGrace = duration > 0;
        session.graceUntil = now + duration;
    }

    private long combatRemaining(Session session, long now) {
        Long hit = lastCombat.get(session.connection.player.getUniqueID());
        return hit == null ? 0 : Math.max(0, COMBAT_GRACE - (now - hit));
    }

    static void markCombat(Entity entity) {
        if (current != null && entity instanceof EntityPlayerMP) {
            Session session = current.sessions.get(((EntityPlayerMP) entity).connection);
            if (session != null && session.mode != WAIT && !session.inGrace) {
                current.lastCombat.put(entity.getUniqueID(), System.nanoTime());
            }
        }
    }

    private void settleAtDisconnect(Session session, Instant wall, long now) {
        WaitingPackets.Disconnect disconnected = session.gate.disconnect;
        if (disconnected != null && now - disconnected.nanos >= 0) {
            charge(session, disconnected.wall, disconnected.nanos, false);
        } else {
            charge(session, wall, now, false);
        }
    }

    private boolean charge(Session session, Instant wall, long now, boolean continuing) {
        try {
            return session.account.charge(wall, now, continuing);
        } catch (IOException error) {
            storageFailed(session, error);
            return false;
        }
    }

    private void storageFailed(Session session, IOException error) {
        session.storageUnavailable = true;
        NoSoloPlay.LOG.error("Solo allowance unavailable for UUID {}", session.connection.player.getUniqueID(), error);
    }

    private void warnIfNeeded(Session session) {
        if (session.mode != SOLO) {
            return;
        }
        long remaining = session.account.remaining();
        if (!session.account.period().equals(session.soundPeriod)) {
            session.soundPeriod = session.account.period();
            session.soundArmed = true;
        }
        if (remaining > SOUND_WARNING) {
            session.soundArmed = true;
        } else if (session.soundArmed) {
            session.soundArmed = false;
            EntityPlayerMP player = session.connection.player;
            session.connection.sendPacket(new SPacketSoundEffect(SoundEvents.BLOCK_NOTE_PLING, SoundCategory.PLAYERS,
                player.posX, player.posY, player.posZ, 0.35F, 1.35F));
        }
        if (!session.warned && settings.countdownWarningSeconds > 0
                && session.account.remaining() <= TimeUnit.SECONDS.toNanos(settings.countdownWarningSeconds)) {
            session.warned = true;
            long seconds = 1 + (session.account.remaining() - 1) / TimeUnit.SECONDS.toNanos(1);
            session.connection.player.sendMessage(new TextComponentTranslation("nosoloplay.solo.warning", seconds));
        }
    }

    private void sync(Session session, Instant wall, long now) {
        long nanos = 0;
        if (session.account != null && !session.storageUnavailable) {
            nanos = session.mode == SOLO ? session.account.remaining() : waitingBalance(session, wall);
        }
        long millis = nanos == 0 ? 0 : 1 + (nanos - 1) / TimeUnit.MILLISECONDS.toNanos(1);
        Network.CHANNEL.sendTo(new Network.Status(session.mode, connected, settings, millis, session.storageUnavailable),
            session.connection.player);
        session.sentMode = session.mode;
        session.sentConnected = connected;
        session.lastSync = now;
    }

    private long waitingBalance(Session session, Instant wall) {
        try {
            return session.account.remaining(wall);
        } catch (IOException error) {
            storageFailed(session, error);
            return 0;
        }
    }

    private void setMode(Session session, byte mode) {
        EntityPlayerMP player = session.connection.player;
        session.mode = mode;
        session.gate.waiting = mode == WAIT;
        if (session.anchor != null && (mode != WAIT || session.anchor.player != player)) {
            Anchor anchor = session.anchor;
            session.anchor = null;
            if (anchor.player == player && player.isEntityAlive() && session.connection.netManager.isChannelOpen()) {
                anchor.hold();
                syncPosition(player);
                player.sendContainerToPlayer(player.inventoryContainer);
                player.connection.sendPacket(new SPacketUpdateHealth(player.getHealth(), player.getFoodStats().getFoodLevel(),
                    player.getFoodStats().getSaturationLevel()));
            }
        }
        if (mode == WAIT && session.anchor == null && player.isEntityAlive() && !player.queuedEndExit) {
            player.interactionManager.cancelDestroyingBlock();
            player.resetActiveHand();
            if (player.openContainer != player.inventoryContainer) {
                player.closeScreen();
            }
            if (player.isPlayerSleeping()) {
                player.wakeUpPlayer(false, true, false);
            }
            player.dismountRidingEntity();
            if (player.getSpectatingEntity() != player) {
                player.setSpectatingEntity(player);
            }
            syncPosition(player);
            session.anchor = new Anchor(player);
        }
    }

    private static void syncPosition(EntityPlayerMP player) {
        player.connection.setPlayerLocation(player.posX, player.posY, player.posZ, player.rotationYaw, player.rotationPitch);
    }

    public static boolean frozen(Entity entity) {
        if (current == null || !(entity instanceof EntityPlayerMP)) {
            return false;
        }
        EntityPlayerMP player = (EntityPlayerMP) entity;
        Session session = current.sessions.get(player.connection);
        return session != null && session.anchor != null && session.anchor.player == player;
    }

    public static boolean rejectPacket(NetHandlerPlayServer connection, Packet<?> packet) {
        Session session = current == null ? null : current.sessions.get(connection);
        if (session == null || session.mode != WAIT) {
            return false;
        }
        return WaitingPackets.blocks(packet) || (packet.getClass() == CPacketClientStatus.class
            && connection.player.isEntityAlive() && !connection.player.queuedEndExit);
    }

    private static final class Session {
        final NetHandlerPlayServer connection;
        final WaitingPackets gate = new WaitingPackets();
        AllowanceStore.Account account;
        Anchor anchor;
        byte mode = OPEN, sentMode = OPEN;
        boolean wasMultiplayer, inGrace, warned, storageUnavailable, soundArmed;
        LocalDate soundPeriod;
        boolean firstEvaluation = true;
        long graceUntil, lastSync;
        int sentConnected;

        Session(NetHandlerPlayServer connection) {
            this.connection = connection;
        }
    }

    private static final class Anchor {
        final EntityPlayerMP player;
        final double x, y, z, motionX, motionY, motionZ;
        final float yaw, pitch, fallDistance;

        Anchor(EntityPlayerMP player) {
            this.player = player;
            x = player.posX;
            y = player.posY;
            z = player.posZ;
            yaw = player.rotationYaw;
            pitch = player.rotationPitch;
            motionX = player.motionX;
            motionY = player.motionY;
            motionZ = player.motionZ;
            fallDistance = player.fallDistance;
        }

        void hold() {
            if (!player.isEntityAlive()) {
                return;
            }
            if (player.posX != x || player.posY != y || player.posZ != z) {
                player.setPosition(x, y, z);
            }
            player.rotationYaw = yaw;
            player.rotationPitch = pitch;
            player.motionX = motionX;
            player.motionY = motionY;
            player.motionZ = motionZ;
            player.fallDistance = fallDistance;
        }
    }
}
