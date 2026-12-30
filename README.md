# Biome Compass (Fabric, Minecraft 26.4.1)

## Gerar o .jar pelo GitHub (sem instalar nada)
1. Crie um repositório no GitHub e envie TODO o conteúdo desta pasta, incluindo a pasta oculta `.github`.
2. Abra a aba **Actions** e escolha **build** (se não iniciar sozinho, clique em **Run workflow**).
3. Ao terminar, baixe o artefato **biomecompass-jar** e extraia `biomecompass-1.0.0.jar`.

## Ou no PC
Com o JDK 25 instalado: `gradlew.bat build` (Windows) ou `./gradlew build`. O jar sai em `build/libs/`.

## Instalar
Fabric Loader 0.20.1 ou superior + Fabric API para 26.4.1. Coloque os dois jars em `mods`.
No multiplayer, instale no servidor e em todos os clientes.

## Usar
Receita: bússola no centro, 8 tábuas (qualquer tipo) em volta. Clique com o botão direito para abrir o menu.
O painel com ponteiro aparece enquanto a bússola está em uma das mãos.

## Limites
- Raio de busca: 6400 blocos, amostrado a cada 32 blocos; biomas muito pequenos podem escapar.
- O destino é o mais próximo entre as amostras, não necessariamente o mais próximo absoluto.
- A busca roda em fatias de 4 ms por tick, então biomas raros podem demorar.
- Em biomas de superfície, o Y é a altura da amostra, não a do chão.
- O ponteiro fica no painel; o ícone do item é fixo.
- A busca em inglês usa o ID do bioma (ex.: "lush caves").

## Testes a fazer
- [ ] Receita com várias madeiras
- [ ] Planícies, deserto, campos de cogumelos
- [ ] Lush Caves, Dripstone Caves, Deep Dark (confira o Y com F3)
- [ ] Ponteiro, distância e mensagem de chegada
- [ ] Dois jogadores com destinos diferentes
- [ ] Mundo antigo, sem travamentos
- [ ] Bioma de outra dimensão e bioma não encontrado
- [ ] Reiniciar o jogo e ver o destino salvo
