# STATUS DO PROJETO — MangaLingo AI

Última atualização: 2026-11-26 (sessão de desenvolvimento 1)

## Resumo
App Android nativo (Kotlin + Jetpack Compose) com navegador integrado que traduz texto HTML e texto
dentro de imagens (OCR on-device) para PT-BR, desenhando a tradução sobre os balões originais.

## Ambiente de build verificado
| Item | Versão |
|---|---|
| JDK (build) | OpenJDK 21.0.7 (JBR do Android Studio) |
| Gradle | 8.13 (wrapper) |
| Android Gradle Plugin | 8.13.2 |
| Kotlin | 2.2.20 |
| compileSdk / targetSdk | 36 / 36 |
| minSdk | 26 (Android 8.0) |
| Emulador de teste | AVD `MangaLingo_API36`, Android 16 (API 36), x86_64, Google Play |

## Etapas

### Etapa 1 — Auditoria e fundação — CONCLUÍDA
- Especificação lida e movida para `docs/especificacao/`.
- Projeto Gradle com módulos `:core` (Kotlin puro, testável na JVM) e `:app` (Android).
- Chave de assinatura de TESTE criada em `keystore/` (identificada como não-produção).

### Etapa 2 — Navegador integrado — CONCLUÍDA E TESTADA (emulador)
- WebView com barra de endereço, voltar/avançar/atualizar, abas simples, favoritos, histórico.
- Segurança: sem acesso a arquivos/conteúdo, mixed content bloqueado, Safe Browsing, câmera/mic/localização negados, esquemas externos só com gesto do usuário.
- Testado: Wikipedia (HTTPS) e página de teste interna carregam.

### Etapa 3 — Tradução automática HTML — CONCLUÍDA E TESTADA (emulador)
- Script injetado com ponte JS autenticada por token aleatório; TreeWalker de nós visíveis; exclui scripts, formulários, navegação, `translate=no`.
- MutationObserver com debounce e proteção contra laços; restauração do original.
- Provedor real: ML Kit Translate on-device (download do modelo na 1ª vez).
- Testado: artigo da Wikipedia traduzido en→pt preservando links e estrutura.

### Etapa 4 — OCR + tradução contextual + substituição visual — CONCLUÍDA E TESTADA (emulador)
- OCR ML Kit v2 (latim, japonês, coreano, chinês), faixas para webtoons altos, escolha automática do reconhecedor.
- Agrupamento de linhas em balões, ordem de leitura (RTL para JA), filtro de ruído, baixa confiança sinalizada.
- Refinamento de texto vertical japonês (separação de colunas por projeção).
- Restauração local (máscara + preenchimento por difusão) para balões lisos; modo cartão para fundos complexos; original nunca alterado.
- Ajuste tipográfico (busca binária do tamanho da fonte; cartão maior se não couber).
- Testes instrumentados de OCR: EN, JA (horizontal e vertical), KO — 3/3 aprovados.
- Verificado visualmente: página EN e JA traduzidas sobre os balões.

### Pendente nesta sessão
- Verificação visual após ajustes (inpainting, vertical), webtoon KO, alternar original, inspetor de balão.
- Modo flutuante: implementado, ainda não testado.
- APK release, README, relatório final.

## Dependências externas
- Modelos de tradução ML Kit (~30 MB por idioma) baixados dos servidores do Google na 1ª tradução de cada par.
- Provedores opcionais Claude (Anthropic) e servidor compatível com OpenAI exigem chave/servidor do usuário.
- No emulador desta máquina, downloads grandes via TLS falharam uma vez com `BAD_RECORD_MAC` (rede do host); o retry automático concluiu.
