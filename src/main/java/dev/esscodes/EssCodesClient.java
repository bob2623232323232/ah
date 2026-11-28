package dev.esscodes;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import org.lwjgl.glfw.GLFW;

public class EssCodesClient implements ClientModInitializer {
    public static KeyMapping OPEN;

    @Override
    public void onInitializeClient() {
        Theme.apply(Config.get().theme);
        BalanceTracker.load();
        ComboTracker.load();
        AuctionTracker.load();
        TeamTracker.load();
        BankHelper.register();
        AhOverlay.register();

        OPEN = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.esscodes.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (OPEN.consumeClick()) {
                mc.setScreen(new EssScreen());
            }
            BalanceTracker.tick(mc);
            ComboTracker.tick(mc);
            AuctionTracker.tick(mc);
            TeamTracker.tick(mc);
            BankHelper.tick(mc);
        });

        // Runs for every system/game chat line. Returning false hides the line (used for our own /bal replies).
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay) return true;
            String s = message.getString();
            if (TeamTracker.onChat(s)) return false;
            return !BalanceTracker.onChat(s);
        });

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && player == Minecraft.getInstance().player && entity instanceof LivingEntity) {
                ComboTracker.hit();
            }
            return InteractionResult.PASS;
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            Config.save();
            BalanceTracker.save();
            ComboTracker.save();
            AuctionTracker.save();
            TeamTracker.save();
        });
    }
}
