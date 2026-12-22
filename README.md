# MangaLingo AI

Aplicativo Android nativo que traduz **ativamente** mangás, manhwas, webtoons e páginas web para
**português brasileiro**: você abre o capítulo no navegador integrado e a tradução aparece sobre
os balões originais, com o texto original removido quando o fundo permite.

## Funcionalidades
- **Navegador integrado** (WebView): endereço, voltar/avançar/atualizar, abas, favoritos, histórico, aviso de conexão não segura.
- **Tradução automática de HTML**: detecta texto visível, traduz em lotes, observa conteúdo dinâmico (MutationObserver), restaura o original.
- **OCR de imagens no aparelho** (ML Kit v2): latim (EN/ES/FR/PT…), japonês (horizontal e vertical), coreano e chinês. Webtoons altos são processados em faixas.
- **Balões**: agrupamento de linhas, ordem de leitura (direita→esquerda para mangá), filtro de ruído, regiões de baixa confiança apenas sinalizadas.
- **Substituição visual**: restauração local do fundo (máscara + difusão) em balões lisos; cartão opaco em fundos complexos; ajuste automático do tamanho da fonte. A imagem original nunca é alterada.
- **Controles**: pausar/retomar, mostrar original ↔ tradução, refazer OCR, idioma de origem rápido, toque no balão para ver original/tradução, **corrigir** (correção reaplicada sempre) e **reportar erro** (salvo localmente, exportável).
- **Provedores de tradução** (interface desacoplada):
  - *No aparelho* (padrão): ML Kit Translate — gratuito, offline após baixar o modelo (~30 MB por idioma).
  - *Claude (Anthropic)*: tradução contextual da página inteira, glossário, honoríficos, estilo; requer sua chave de API.
  - *Servidor compatível com OpenAI* (ex.: LM Studio/Ollama no seu PC): URL/modelo/chave configuráveis.
- **Modo flutuante** (opcional): botão sobre outros apps; captura a tela via MediaProjection somente após consentimento e ao tocar no botão; desenha a tradução numa camada de sobreposição.
- **Privacidade**: sem conta; nenhuma chave embutida; chaves do usuário cifradas no Android Keystore; provedores remotos exigem autorização explícita e recebem só o texto (não as imagens); sem logs de conteúdo; limpeza de cache, correções, histórico e dados de sites.

## Instalação no celular
1. Copie o APK para o celular. Para a maioria dos aparelhos (64 bits) use `MangaLingoAI-<versão>-arm64-v8a.apk`; em dúvida use o `universal`.
2. Abra o arquivo e permita "instalar apps desconhecidos" para o gerenciador de arquivos/navegador.
3. Abra o MangaLingo AI → **Página de teste** para validar OCR e tradução.
4. Na primeira tradução de cada idioma o app baixa o modelo (~30 MB); use Wi‑Fi.

Requisitos: Android 8.0 (API 26) ou superior. `minSdk 26` cobre a grande maioria dos aparelhos em uso, oferece APIs necessárias (PixelCopy, canais de notificação, ícones adaptativos) e é compatível com ML Kit e Compose.

## Compilação
Pré-requisitos: Android SDK (platform 36, build-tools 35+), JDK 17–21.
```bash
# Windows (PowerShell): $env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
./gradlew clean test                 # testes unitários (core + app)
./gradlew assembleDebug              # APKs debug em app/build/outputs/apk/debug/
./gradlew assembleRelease            # APKs release em app/build/outputs/apk/release/
./gradlew connectedDebugAndroidTest  # testes instrumentados (emulador/aparelho conectado)
python tools/gen_demo_assets.py      # (opcional) regenera as imagens da página de teste
```
### Assinatura do release
Sem configuração, o release é assinado com a chave de depuração local do Android (só para testes). Para assinar com a sua chave, crie
`release-signing.properties` na raiz (não versionado):
```
storeFile=caminho/da/sua.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

## Arquitetura
```
core/   Kotlin puro (testável na JVM): modelos, agrupamento de balões, ordem de leitura,
        coordenadas normalizadas, faixas (tiling), inpainting, separação de colunas verticais,
        ajuste tipográfico, glossário, chaves de cache, prompt/parse de LLM.
app/
  browser/      WebView, abas, ponte JS autenticada (BrowserTab, TabManager)
  assets/mangalingo.js  script injetado: DOM, observadores, camada visual
  ocr/          ML Kit Text Recognition + refinamento de texto vertical
  translation/  provedores (ML Kit, Claude, OpenAI-compat) e TranslationService (cache, glossário, idioma)
  image/        carregamento de imagens, ImagePipeline (OCR→balões→tradução→patches)
  storage/      DataStore (preferências), SQLite (cache, correções, histórico, favoritos, relatos),
                cache de resultados em disco, SecureStore (Keystore)
  floating/     modo flutuante (MediaProjection + sobreposição)
  ui/           telas Compose (Início, Navegador, Configurações, Histórico, Inspetor)
```
Fluxo de imagem: imagem visível → bytes (canvas same-origin, download com Referer/cookies do WebView,
ou captura da área visível como fallback) → hash/cache → OCR por faixas → balões → tradução contextual →
recortes restaurados → JSON com coordenadas normalizadas (0..1) → camada posicionada sobre a `<img>`.

## Dependências e licenças
| Biblioteca | Versão | Licença |
|---|---|---|
| Kotlin, kotlinx.coroutines, kotlinx.serialization | 2.2.20 / 1.10.2 / 1.9.0 | Apache 2.0 |
| AndroidX (core, activity, lifecycle, webkit, datastore), Compose BOM | 2025.10.01 | Apache 2.0 |
| ML Kit Text Recognition v2 (latin/japanese/korean/chinese) | 16.0.1 | Termos de serviço ML Kit (Google APIs) |
| ML Kit Translate / Language ID | 17.0.3 / 17.0.6 | Termos de serviço ML Kit (Google APIs) |
| Anthropic Java SDK | 3.14.0 | MIT |
| OkHttp | 4.12.0 | Apache 2.0 |

## Limitações conhecidas
- OCR de caligrafia, texto artístico/SFX estilizado e imagens de baixa resolução é limitado.
- Texto vertical japonês: refinamento por colunas funciona em balões regulares; layouts irregulares podem falhar.
- Tradução no aparelho (ML Kit) é balão a balão (sem contexto entre balões) e usa inglês como pivô; qualidade inferior aos provedores com IA.
- Fundos complexos recebem cartão sobreposto em vez de remoção do texto.
- Texto claro sobre fundo escuro é restaurado, mas a separação de colunas verticais assume texto escuro.
- Sites com canvas, Shadow DOM, CSP restritiva ou proteção contra hotlink podem exigir o fallback por captura (só a área visível).
- O app não contorna login, paywall ou DRM, e não baixa capítulos.

## Licença

O código deste projeto usa a [licença MIT](LICENSE). ML Kit, AndroidX e as demais dependências mantêm as próprias licenças.
