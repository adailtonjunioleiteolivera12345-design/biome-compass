package br.biomecompass.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import br.biomecompass.Net;
import br.biomecompass.client.Prefs.Option;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class BiomeScreen extends Screen {
	private static final String[] DIMENSIONS = {"Overworld", "Nether", "End"};
	private static final String[] SECTIONS = {"Lista", "Aparência", "Navegação", "Alertas", "Busca"};

	private final List<Net.Entry> all;
	private final List<Button> rows = new ArrayList<>();
	private final List<Net.Entry> shown = new ArrayList<>();
	private String query = "";
	private int dim, page, perPage, rowStep, left, panel;
	private boolean settings, confirmReset;
	private int section;

	public BiomeScreen(int currentDim, List<Net.Entry> biomes) {
		super(Component.translatable("bc.title"));
		this.all = new ArrayList<>(biomes);
		int last = Prefs.lastDim();
		this.dim = Prefs.on(Option.REMEMBER_DIM) && last >= 0 ? last : currentDim;
	}

	@Override
	protected void init() {
		panel = Math.min(330, width - 10);
		left = (width - panel) / 2;
		rows.clear();
		shown.clear();
		if (settings) {
			initSettings();
		} else {
			initList();
		}
	}

	private Button button(String label, int x, int y, int w, int h, Runnable action) {
		return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
				.bounds(x, y, w, h).build());
	}

	private void initList() {
		boolean manual = !Prefs.on(Option.AUTO_GUIDE);
		rowStep = Prefs.on(Option.ROWS) ? 26 : 21;
		int fit = Math.max(1, (height - 66 - (manual ? 50 : 27)) / rowStep);
		int wanted = new int[] {fit, 4, 6, 8}[Prefs.get(Option.PER_PAGE)];
		perPage = Math.min(fit, wanted);

		EditBox search = new EditBox(font, left, 20, panel - 104, 18, Component.translatable("bc.search"));
		search.setHint(Component.translatable("bc.search"));
		search.setValue(query);
		search.setResponder(value -> {
			query = value;
			page = 0;
			refresh();
		});
		addRenderableWidget(search);
		button("⚙ Configurações", left + panel - 100, 20, 100, 18, () -> {
			settings = true;
			rebuildWidgets();
		});

		int tabWidth = panel / DIMENSIONS.length;
		for (int i = 0; i < DIMENSIONS.length; i++) {
			int index = i;
			Button tab = button(DIMENSIONS[i], left + i * tabWidth, 42, tabWidth - 2, 18, () -> {
				dim = index;
				page = 0;
				Prefs.setLastDim(index);
				if (Prefs.on(Option.CLEAR_SEARCH)) query = "";
				rebuildWidgets();
			});
			tab.active = dim != i; // a aba atual fica marcada
		}

		int bottom = height - 24;
		if (manual && BiomeCompassClient.state != null && BiomeCompassClient.state.status() == Net.FOUND
				&& !BiomeCompassClient.state.guiding()) {
			button("Iniciar guia", left, bottom - 22, panel, 20, () -> choose("*"));
		}
		button("<", left, bottom, 24, 20, () -> { page--; refresh(); });
		button(">", left + 26, bottom, 24, 20, () -> { page++; refresh(); });
		button(Component.translatable("bc.cancel").getString(), left + 56, bottom, panel - 138, 20, () -> choose(""));
		button(Component.translatable("bc.close").getString(), left + panel - 78, bottom, 78, 20, this::onClose);

		refresh();
		setInitialFocus(search);
	}

	private void initSettings() {
		int bottom = height - 24;
		if (confirmReset) {
			button("Sim, restaurar", left, height / 2, panel / 2 - 2, 20, () -> {
				Prefs.reset();
				confirmReset = false;
				rebuildWidgets();
			});
			button("Não", left + panel / 2 + 2, height / 2, panel / 2 - 2, 20, () -> {
				confirmReset = false;
				rebuildWidgets();
			});
			return;
		}
		int tabWidth = panel / SECTIONS.length;
		for (int i = 0; i < SECTIONS.length; i++) {
			int index = i;
			Button tab = button(SECTIONS[i], left + i * tabWidth, 22, tabWidth - 2, 18, () -> {
				section = index;
				rebuildWidgets();
			});
			tab.active = section != i;
		}
		int y = 48;
		for (Option option : Option.values()) {
			if (option.section != section) continue;
			button(option.label + ": " + option.values[Prefs.get(option)], left, y, panel, 20, () -> {
				Prefs.set(option, (Prefs.get(option) + 1) % option.values.length);
				page = 0;
				rebuildWidgets();
			});
			y += 23;
		}
		button("Voltar", left, bottom, panel / 2 - 2, 20, () -> {
			settings = false;
			rebuildWidgets();
		});
		button("Restaurar padrão", left + panel / 2 + 2, bottom, panel / 2 - 2, 20, () -> {
			confirmReset = true;
			rebuildWidgets();
		});
	}

	private static String normalize(String s) {
		return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
	}

	private static String name(Net.Entry e) {
		return BiomeCompassClient.biomeName(e.id()).getString();
	}

	private void refresh() {
		rows.forEach(this::removeWidget);
		rows.clear();
		shown.clear();

		Comparator<Net.Entry> byName = Comparator.comparing(e -> normalize(name(e)));
		Comparator<Net.Entry> order = switch (Prefs.get(Option.SORT)) {
			// só quem já foi procurado tem distância; os demais vão para o fim
			case 1 -> Comparator.<Net.Entry>comparingInt(e -> e.distance() < 0 ? Integer.MAX_VALUE : e.distance())
					.thenComparing(byName);
			// dentro da aba: biomas da dimensão onde o jogador está primeiro
			case 2 -> Comparator.<Net.Entry, Boolean>comparing(e -> !e.available()).thenComparing(e -> e.id());
			default -> byName;
		};
		String wanted = normalize(query.trim());
		List<Net.Entry> filtered = all.stream()
				.filter(e -> e.dim() == dim)
				.filter(e -> !Prefs.on(Option.SHOW) || e.discovered())
				.filter(e -> normalize(name(e)).contains(wanted)
						|| e.id().replace('_', ' ').contains(wanted) || e.id().contains(wanted))
				.sorted(order)
				.toList();
		int pages = Math.max(1, (filtered.size() + perPage - 1) / perPage);
		page = Math.floorMod(page, pages);

		int indent = Prefs.on(Option.ICONS) ? 22 : 0;
		for (int i = page * perPage; i < Math.min(filtered.size(), (page + 1) * perPage); i++) {
			Net.Entry e = filtered.get(i);
			String label = name(e);
			if (!e.available()) label += " " + Component.translatable("bc.unavailable").getString();
			else if (Prefs.get(Option.SORT) == 1 && e.distance() >= 0) label += " - " + e.distance() + " m";
			Button row = button(label, left + indent, 66 + rows.size() * rowStep, panel - indent, rowStep - 2,
					() -> choose(e.id()));
			row.active = e.available();
			rows.add(row);
			shown.add(e);
		}
	}

	private void choose(String id) {
		ClientPlayNetworking.send(new Net.Select(id, Prefs.on(Option.AUTO_GUIDE)));
		onClose();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		int[] theme = Prefs.theme();
		g.fill(0, 0, width, height, 0xC0050A07);
		g.fill(left - 5, 3, left + panel + 5, height - 1, theme[0]);
		g.fill(left - 4, 4, left + panel + 4, height - 2, theme[1]);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		String heading = !settings ? title.getString()
				: confirmReset ? "Apagar as preferências personalizadas?" : "Configurações > " + SECTIONS[section];
		g.centeredText(font, heading, width / 2, 8, Prefs.theme()[2]);
		if (!settings && Prefs.on(Option.ICONS)) {
			for (int i = 0; i < shown.size(); i++) {
				Net.Entry e = shown.get(i);
				g.item(Icons.of(e.id(), e.dim()), left + 2, 66 + i * rowStep + (rowStep - 18) / 2);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
