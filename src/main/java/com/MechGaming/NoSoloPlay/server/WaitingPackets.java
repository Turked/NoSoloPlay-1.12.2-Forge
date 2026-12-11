package com.MechGaming.NoSoloPlay.server;

import com.google.common.collect.ImmutableSet;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;
import java.time.Instant;
import java.util.Set;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.CPacketAnimation;
import net.minecraft.network.play.client.CPacketClickWindow;
import net.minecraft.network.play.client.CPacketClientSettings;
import net.minecraft.network.play.client.CPacketClientStatus;
import net.minecraft.network.play.client.CPacketCloseWindow;
import net.minecraft.network.play.client.CPacketConfirmTransaction;
import net.minecraft.network.play.client.CPacketCreativeInventoryAction;
import net.minecraft.network.play.client.CPacketCustomPayload;
import net.minecraft.network.play.client.CPacketEnchantItem;
import net.minecraft.network.play.client.CPacketEntityAction;
import net.minecraft.network.play.client.CPacketHeldItemChange;
import net.minecraft.network.play.client.CPacketInput;
import net.minecraft.network.play.client.CPacketPlaceRecipe;
import net.minecraft.network.play.client.CPacketPlayer;
import net.minecraft.network.play.client.CPacketPlayerAbilities;
import net.minecraft.network.play.client.CPacketPlayerDigging;
import net.minecraft.network.play.client.CPacketPlayerTryUseItem;
import net.minecraft.network.play.client.CPacketPlayerTryUseItemOnBlock;
import net.minecraft.network.play.client.CPacketRecipeInfo;
import net.minecraft.network.play.client.CPacketResourcePackStatus;
import net.minecraft.network.play.client.CPacketSeenAdvancements;
import net.minecraft.network.play.client.CPacketSpectate;
import net.minecraft.network.play.client.CPacketSteerBoat;
import net.minecraft.network.play.client.CPacketUpdateSign;
import net.minecraft.network.play.client.CPacketUseEntity;
import net.minecraft.network.play.client.CPacketVehicleMove;

final class WaitingPackets extends ChannelInboundHandlerAdapter {
    // Match the exact vanilla packet types so additional packets can reach their own handlers.
    private static final Set<Class<?>> BLOCKED_PACKETS = ImmutableSet.of(
        CPacketAnimation.class, CPacketClickWindow.class, CPacketClientSettings.class,
        CPacketCloseWindow.class, CPacketConfirmTransaction.class, CPacketCreativeInventoryAction.class,
        CPacketEnchantItem.class, CPacketEntityAction.class, CPacketHeldItemChange.class, CPacketInput.class,
        CPacketPlaceRecipe.class, CPacketPlayer.class, CPacketPlayer.Position.class,
        CPacketPlayer.PositionRotation.class, CPacketPlayer.Rotation.class, CPacketPlayerAbilities.class,
        CPacketPlayerDigging.class, CPacketPlayerTryUseItem.class, CPacketPlayerTryUseItemOnBlock.class,
        CPacketRecipeInfo.class, CPacketResourcePackStatus.class, CPacketSeenAdvancements.class,
        CPacketSpectate.class, CPacketSteerBoat.class, CPacketUpdateSign.class, CPacketUseEntity.class,
        CPacketVehicleMove.class);

    // These are the vanilla gameplay channels handled by NetHandlerPlayServer.processCustomPayload.
    private static final Set<String> BLOCKED_PAYLOADS = ImmutableSet.of(
        "MC|BEdit", "MC|BSign", "MC|TrSel", "MC|AdvCmd", "MC|AutoCmd", "MC|Beacon",
        "MC|ItemName", "MC|Struct", "MC|PickItem");

    volatile boolean waiting;
    volatile Disconnect disconnect;

    @Override
    public void channelInactive(ChannelHandlerContext context) throws Exception {
        disconnect = new Disconnect(Instant.now(), System.nanoTime());
        super.channelInactive(context);
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
        if (waiting && message instanceof Packet && blocks((Packet<?>) message)) {
            if (message instanceof CPacketCustomPayload) {
                ReferenceCountUtil.release(((CPacketCustomPayload) message).getBufferData());
            } else {
                ReferenceCountUtil.release(message);
            }
            return;
        }
        super.channelRead(context, message);
    }

    static boolean blocks(Packet<?> packet) {
        Class<?> type = packet.getClass();
        if (type == CPacketClientStatus.class) {
            return ((CPacketClientStatus) packet).getStatus() != CPacketClientStatus.State.PERFORM_RESPAWN;
        }
        if (type == CPacketCustomPayload.class) {
            return BLOCKED_PAYLOADS.contains(((CPacketCustomPayload) packet).getChannelName());
        }
        return BLOCKED_PACKETS.contains(type);
    }

    static final class Disconnect {
        final Instant wall;
        final long nanos;

        Disconnect(Instant wall, long nanos) {
            this.wall = wall;
            this.nanos = nanos;
        }
    }
}
