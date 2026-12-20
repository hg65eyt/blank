package com.example.randomserver;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Simple feedback screen shown when no valid random server can be chosen.
 */
public class RandomServerErrorScreen extends Screen {
	private final Screen parent;
	private final Component message;

	public RandomServerErrorScreen(Screen parent, Component message) {
		super(Component.translatable("randomserver.error.title"));
		this.parent = parent;
		this.message = message;
	}

	@Override
	protected void init() {
		int buttonWidth = 150;
		int buttonHeight = 20;
		int centerY = this.height / 2 + 24;

		this.addRenderableWidget(Button.builder(
				Component.translatable("randomserver.button.open_multiplayer"),
				button -> {
					if (this.minecraft != null) {
						this.minecraft.gui.setScreen(new JoinMultiplayerScreen(this.parent));
					}
				})
			.bounds(this.width / 2 - buttonWidth - 4, centerY, buttonWidth, buttonHeight)
			.build());

		this.addRenderableWidget(Button.builder(
				Component.translatable("randomserver.button.back"),
				button -> this.onClose())
			.bounds(this.width / 2 + 4, centerY, buttonWidth, buttonHeight)
			.build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 42, 0xFFFFFFFF);

		List<FormattedCharSequence> lines = this.font.split(this.message, Math.max(180, this.width - 80));
		int y = this.height / 2 - 18;
		for (FormattedCharSequence line : lines) {
			graphics.centeredText(this.font, line, this.width / 2, y, 0xFFDDDDDD);
			y += this.font.lineHeight + 2;
		}
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}
}
