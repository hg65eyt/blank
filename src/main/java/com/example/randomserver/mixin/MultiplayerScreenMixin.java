package com.example.randomserver.mixin;

import com.example.randomserver.RandomServerClient;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(JoinMultiplayerScreen.class)
public abstract class MultiplayerScreenMixin extends Screen {
	protected MultiplayerScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void randomserver$addButton(CallbackInfo ci) {
		if (!RandomServerClient.getConfig().showOnMultiplayerScreen) {
			return;
		}

		int buttonWidth = 98;
		int buttonHeight = 20;
		int x = this.width - buttonWidth - 6;
		int y = 6;

		this.addRenderableWidget(Button.builder(
				Component.translatable("randomserver.button.random"),
				button -> RandomServerClient.connectToRandomServer(this))
			.bounds(x, y, buttonWidth, buttonHeight)
			.tooltip(Tooltip.create(Component.translatable("randomserver.button.tooltip")))
			.build());
	}
}
