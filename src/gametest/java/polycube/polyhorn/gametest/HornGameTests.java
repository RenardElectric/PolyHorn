package polycube.polyhorn.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import polycube.polyhorn.HornType;
import polycube.polyhorn.PolyHorn;

import java.util.UUID;

@SuppressWarnings("removal")
public final class HornGameTests {
    private static void use(ServerPlayer player, ItemStack horn, boolean sneak) {
        player.setItemInHand(InteractionHand.MAIN_HAND, horn);
        player.setShiftKeyDown(sneak);
        UseItemCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    @GameTest
    public void spectatorCanUseFramedHornWithoutTakingIt(GameTestHelper helper) {
        // GameTestHelper's mock player always reports Creative, even after setGameMode.
        var level = helper.getLevel();
        var server = level.getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "HornVisitor"), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            var destination = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
            player.setPos(destination);
            var horn = HornType.RETURN.createItem();
            use(player, horn, true);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setGameMode(GameType.SPECTATOR);
            helper.assertTrue(player.isSpectator(), "The visitor must be a spectator");
            player.setPos(destination.add(1, 0, 0));
            var frame = new ItemFrame(helper.getLevel(), player.blockPosition(), Direction.NORTH);
            frame.setItem(horn.copy(), false);
            UseEntityCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, frame, new EntityHitResult(frame));
            helper.assertTrue(player.position().equals(destination), "A spectator can activate a framed horn");
            helper.assertTrue(ItemStack.matches(frame.getItem(), horn) && player.getMainHandItem().isEmpty(),
                    "Using a framed horn must leave the original horn in the frame");
        } finally {
            server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
        helper.succeed();
    }

    @GameTest
    public void destinationAndFacingTravelWithTheHorn(GameTestHelper helper) {
        var owner = helper.makeMockServerPlayerInLevel();
        var visitor = helper.makeMockServerPlayerInLevel();
        var first = HornType.RETURN.createItem();
        var second = HornType.RETURN.createItem();
        var destination = helper.absoluteVec(new Vec3(1.25, 2, 1.75));
        owner.snapTo(destination.x, destination.y, destination.z, 45, 15);
        use(owner, first, true);
        owner.setPos(destination.add(1, 0, 0));
        use(owner, second, true);
        visitor.setPos(destination.add(0, 0, 1));
        visitor.fallDistance = 12;
        use(visitor, first.copy(), false);
        helper.assertTrue(visitor.position().equals(destination), "The first horn must keep its own destination");
        helper.assertTrue(visitor.getYRot() == 45 && visitor.getXRot() == 15, "Return must restore facing");
        helper.assertTrue(visitor.fallDistance == 0, "Return must cancel fall damage");
        helper.assertTrue(visitor.getCooldowns().isOnCooldown(HornType.ORIGIN.createItem()), "Both horn types share a cooldown");
        use(visitor, second, false);
        helper.assertTrue(visitor.position().equals(destination), "A second horn cannot bypass cooldown");
        owner.discard();
        visitor.discard();
        helper.succeed();
    }

    @GameTest
    public void unsetHornDoesNotMovePlayerOrSpendCooldown(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var start = player.position();
        var horn = HornType.RETURN.createItem();
        use(player, horn, false);
        helper.assertTrue(player.position().equals(start), "An unset horn must not teleport");
        helper.assertTrue(!player.getCooldowns().isOnCooldown(horn), "Failed use must not start cooldown");
        player.discard();
        helper.succeed();
    }

    @GameTest
    public void zeroCooldownAllowsImmediateReuse(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var config = PolyHorn.config();
        int previous = config.getHornCooldown();
        try {
            config.setHornCooldown(0).getOrThrow();
            var start = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
            player.setPos(start);
            var horn = HornType.RETURN.createItem();
            use(player, horn, true);
            for (int i = 0; i < 2; i++) {
                player.setPos(start.add(1, 0, 0));
                use(player, horn, false);
                helper.assertTrue(player.position().equals(start), "Zero cooldown must allow consecutive uses");
            }
        } finally {
            config.setHornCooldown(previous).getOrThrow();
            player.discard();
        }
        helper.succeed();
    }
}
