package io.github.terrorthomaz.ecology.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

/** A player without a game window. It keeps the world around it active like a real player does. */
final class TestPlayer {
    private TestPlayer() {
    }

    static ServerPlayer join(ServerLevel level, String name, double x, double y, double z) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) {
                // Nobody reads the packets, so drop them instead of letting them pile up in memory.
                if (packet instanceof ClientboundKeepAlivePacket keepAlive) {
                    level.getServer().execute(() ->
                            player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keepAlive.getId())));
                }
                ReferenceCountUtil.release(packet);
                promise.setSuccess();
            }
        }, connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.CREATIVE);
        move(player, x, y, z);
        return player;
    }

    /** Moves the player and the loaded area with it, which normally waits for an answer from the game window. */
    static void move(ServerPlayer player, double x, double y, double z) {
        ServerLevel level = player.level();
        player.teleportTo(level, x, y, z, Set.of(), 0, 0, false);
        level.getChunkSource().move(player);
    }
}
