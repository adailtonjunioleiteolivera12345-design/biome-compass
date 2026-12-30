package br.biomecompass.client;

import br.biomecompass.BiomeCompass;
import br.biomecompass.Net;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

public class BiomeCompassClient implements ClientModInitializer {
	static Net.State state;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(Net.Menu.TYPE, (payload, context) ->
				context.client().execute(() -> context.client().gui.setScreen(new BiomeScreen(payload.biomes()))));
		ClientPlayNetworking.registerGlobalReceiver(Net.State.TYPE, (payload, context) ->
				context.client().execute(() -> state = payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> state = null);
		HudElementRegistry.addLast(BiomeCompass.id("hud"), BiomeCompassClient::hud);
	}

	static Component biomeName(String id) {
		return Component.translatable("biome." + id.replace(':', '.').replace('/', '.'));
	}

	private static void hud(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		Net.State s = state;
		if (player == null || mc.level == null || s == null || s.status() == Net.NONE) return;
		if (!player.getItemInHand(InteractionHand.MAIN_HAND).is(BiomeCompass.COMPASS)
				&& !player.getItemInHand(InteractionHand.OFF_HAND).is(BiomeCompass.COMPASS)) return;

		int w = 170, x = g.guiWidth() - w - 6, y = 6;
		g.fill(x - 1, y - 1, x + w + 1, y + 113, 0xFFC9A23A);
		g.fill(x, y, x + w, y + 112, 0xE0101812);
		g.text(mc.font, biomeName(s.biome()), x + 6, y + 6, 0xFF6EE08A, true);

		if (s.status() != Net.FOUND) {
			String key = s.status() == Net.SEARCHING ? "bc.searching" : "bc.not_found";
			g.textWithWordWrap(mc.font, Component.translatable(key), x + 6, y + 22, w - 12, 0xFFFFFFFF);
			return;
		}
		g.text(mc.font, "X: " + s.pos().getX() + "  Y: " + s.pos().getY() + "  Z: " + s.pos().getZ(),
				x + 6, y + 18, 0xFFFFD866, true);
		if (!mc.level.dimension().identifier().toString().equals(s.dimension())) {
			g.text(mc.font, Component.translatable("bc.other_dim"), x + 6, y + 34, 0xFFFF7777, true);
			return;
		}
		double dx = s.pos().getX() + 0.5 - player.getX();
		double dz = s.pos().getZ() + 0.5 - player.getZ();
		int dy = s.pos().getY() - player.getBlockY();
		int distance = (int) Math.round(Math.hypot(dx, dz));
		g.text(mc.font, Component.translatable("bc.distance", distance), x + 6, y + 30, 0xFFFFFFFF, true);
		g.text(mc.font, "Y " + (dy >= 0 ? "▲ " : "▼ ") + Math.abs(dy) + "   " + cardinal(dx, dz),
				x + 6, y + 42, 0xFFFFFFFF, true);
		g.text(mc.font, Component.translatable("bc.found"), x + 6, y + 100, 0xFF6EE08A, true);

		// Ponteiro relativo para onde o jogador olha.
		double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
		float angle = (float) Math.toRadians(targetYaw - player.getYRot());
		g.pose().pushMatrix();
		g.pose().translate(x + w / 2f, y + 76);
		g.pose().rotate(angle);
		for (int i = 0; i < 8; i++) g.fill(-i - 1, -18 + i, i + 1, -17 + i, 0xFF6EE08A);
		g.fill(-2, -10, 2, 18, 0xFFC9A23A);
		g.pose().popMatrix();
	}

	/** Direção fixa do mundo: Norte = -Z, Leste = +X. */
	private static String cardinal(double dx, double dz) {
		String[] names = {"N", "NE", "L", "SE", "S", "SO", "O", "NO"};
		double deg = Math.toDegrees(Math.atan2(dx, -dz));
		return names[Math.floorMod((int) Math.round(deg / 45.0), 8)];
	}
}
