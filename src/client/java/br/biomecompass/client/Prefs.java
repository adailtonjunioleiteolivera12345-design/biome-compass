package br.biomecompass.client;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;

/** Preferências do jogador, salvas em config/biomecompass.properties. */
final class Prefs {
	private static final Properties VALUES = new Properties();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("biomecompass.properties");
	}

	static void load() {
		if (!Files.exists(file())) return;
		try (Reader reader = Files.newBufferedReader(file())) {
			VALUES.load(reader);
		} catch (IOException | IllegalArgumentException e) {
			System.err.println("[Biome Compass] Falha ao ler preferências: " + e.getMessage());
		}
	}

	private static void save() {
		try (Writer writer = Files.newBufferedWriter(file())) {
			VALUES.store(writer, "Biome Compass");
		} catch (IOException e) {
			System.err.println("[Biome Compass] Falha ao salvar preferências: " + e.getMessage());
		}
	}

	static int get(Option option) {
		try {
			int value = Integer.parseInt(VALUES.getProperty(option.name(), ""));
			return value >= 0 && value < option.values.length ? value : option.standard;
		} catch (NumberFormatException e) {
			return option.standard;
		}
	}

	static boolean on(Option option) {
		return get(option) == 1;
	}

	static void set(Option option, int value) {
		VALUES.setProperty(option.name(), Integer.toString(value));
		save();
	}

	static int lastDim() {
		String value = VALUES.getProperty("lastDim", "-1");
		return value.equals("0") ? 0 : value.equals("1") ? 1 : value.equals("2") ? 2 : -1;
	}

	static void setLastDim(int dim) {
		VALUES.setProperty("lastDim", Integer.toString(dim));
		save();
	}

	static void reset() {
		VALUES.clear();
		save();
	}

	/** section: 0 lista, 1 aparência, 2 navegação, 3 alertas, 4 busca. */
	enum Option {
		SORT(0, 0, "Ordenar por", "Nome", "Distância", "Dimensão"),
		SHOW(0, 0, "Exibir", "Todos", "Descobertos"),
		PER_PAGE(0, 0, "Biomas por página", "Automático", "4", "6", "8"),
		ICONS(1, 1, "Ícones", "Desligado", "Ligado"),
		ROWS(1, 0, "Linhas", "Compactas", "Confortáveis"),
		TEXT(1, 1, "Texto do painel", "75%", "100%", "125%"),
		THEME(1, 0, "Tema", "Exploração", "Oceano", "Nether"),
		DISTANCE(2, 1, "Mostrar distância", "Não", "Sim"),
		FORMAT(2, 2, "Destino em", "Blocos", "Coordenadas", "Ambos"),
		AUTO_GUIDE(2, 1, "Guiar automaticamente", "Não", "Sim"),
		ALERTS(3, 1, "Avisos", "Desligados", "Ligados"),
		ALERT_WHERE(3, 0, "Avisar em", "Tela", "Chat", "Tela e chat"),
		HIDE_REPEATED(3, 1, "Ocultar repetidos", "Não", "Sim"),
		CLEAR_SEARCH(4, 0, "Limpar busca ao trocar de dimensão", "Não", "Sim"),
		REMEMBER_DIM(4, 1, "Lembrar última dimensão", "Não", "Sim");

		final int section, standard;
		final String label;
		final String[] values;

		Option(int section, int standard, String label, String... values) {
			this.section = section;
			this.standard = standard;
			this.label = label;
			this.values = values;
		}
	}

	/** {borda, fundo, destaque} */
	static int[] theme() {
		return switch (get(Option.THEME)) {
			case 1 -> new int[] {0xFF4FA8D8, 0xF00C1622, 0xFF7FD6FF};
			case 2 -> new int[] {0xFFC2553A, 0xF01C0D0B, 0xFFFF9A6E};
			default -> new int[] {0xFFC9A23A, 0xF0101812, 0xFF6EE08A};
		};
	}
}
