# STATUS DO PROJETO — MangaLingo AI

Última atualização: 2026-11-27 — versão **0.1.2** (testada em celular real, incluindo modo flutuante)

## Entrega
| Item | Valor |
|---|---|
| Nome / versão | MangaLingo AI 0.1.2 (versionCode 3) |
| applicationId | `com.mangalingo.ai` (debug: `com.mangalingo.ai.debug`) |
| minSdk / targetSdk / compileSdk | 26 / 36 / 36 |
| Kotlin / Gradle / AGP | 2.2.20 / 8.13 / 8.13.2 |
| Assinatura release | chave de TESTE `keystore/mangalingo-test.keystore` (CN "MangaLingo AI TEST KEY - NAO USAR EM PRODUCAO"), esquema v2 verificado com apksigner |

APKs em `entrega/` (gerados por `./gradlew test assembleDebug assembleRelease`; SHA-256 calculado sobre os arquivos finais, também em `entrega/SHA256SUMS.txt`):

| Arquivo | Tamanho | SHA-256 |
|---|---|---|
| `MangaLingoAI-0.1.2-arm64-v8a-release.apk` (**instalado no celular; hash conferido no aparelho**) | 55,5 MB | `17d45cbb06d9cfe826fcdc4f95cb0a537ec4a9e4812d9ced9decc4d3420ce06d` |
| `MangaLingoAI-0.1.2-armeabi-v7a-release.apk` | 46,5 MB | `131702b1a10f53402bbc15a8cc4a22add5d014165a65b5b7df1d223dd55a8f6a` |
| `MangaLingoAI-0.1.2-x86_64-release.apk` | 57,3 MB | `3be0b3ec73e61e0502af1711c9f0a1cbf66fd6a2426a3bdcff122b31b5f96a38` |
| `MangaLingoAI-0.1.2-universal-release.apk` | 131,5 MB | `ea2af2c7c8a508c75d5750b464ac9ef07d4cb16f8d08bf71da7dd57e77442cde` |
| `MangaLingoAI-0.1.2-universal-debug.apk` | 142,1 MB | `78244231170112c5bcdf506a78b1f5145b1272e27cf6527dd78b0cc7340baf16` |

### Teste em aparelho físico (2026-11-27)
Xiaomi Redmi 13C (23100RN82L), Android 15 (API 35), HyperOS 2, 3,7 GB RAM, arm64-v8a, Wi‑Fi.
- APK release arm64 instalado via USB (requer "Instalar via USB" ligado na HyperOS) e atualizado de 0.1.0 para 0.1.1 mantendo dados.
- Página de teste: EN (5 balões), JA horizontal + **vertical** ("本当にありがとう" → "Muito obrigado") e webtoon KO (4 balões) traduzidos; downloads dos modelos en/ja/ko→pt concluídos na rede real.
- Primeira abertura (incluindo download do modelo en→pt): página EN traduzida em menos de 16 s.
- Reprocessamento sem cache: páginas EN + JA (8 balões) concluídas em ≤ 3,7 s (limite da medição pela árvore de acessibilidade).
- Toque no balão (idioma correto), correção manual aplicada na hora e **persistida após recarregar**; conteúdo dinâmico traduzido; rotação sem perder estado e com overlay realinhado.
- **Modo flutuante (0.1.2)**: sobre o Chrome (Wikipedia em inglês), o botão "文A" capturou a tela inteira e desenhou a tradução PT-BR alinhada sobre o texto em ~4 s; tela já em português → aviso "já está no idioma de destino"; toque na camada fecha a tradução; toque longo no botão encerra serviço e captura (verificado: serviço parado, MediaProjection nula).
- Testes instrumentados no aparelho: não concluídos — a HyperOS impede o executor de testes de abrir a Activity em segundo plano, e cada instalação exige aprovação manual na tela.

## Etapas
| Etapa | Situação |
|---|---|
| 1. Auditoria, arquitetura, projeto Gradle (`:core` + `:app`) | CONCLUÍDA |
| 2. Navegador integrado (abas, favoritos, histórico, segurança) | CONCLUÍDO E TESTADO (emulador) |
| 3. Tradução automática de HTML (ML Kit on-device) | CONCLUÍDO E TESTADO (Wikipedia + página de teste) |
| 4. OCR JA/EN/KO (+ZH), balões, ordem de leitura, texto vertical | CONCLUÍDO E TESTADO (testes instrumentados) |
| 5. Tradução contextual (provedores Claude / OpenAI-compatível) | IMPLEMENTADO; OpenAI-compat testado com servidor simulado; Claude NÃO TESTADO (requer chave do usuário) |
| 6. Substituição visual (inpainting local, cartão, ajuste de fonte) | CONCLUÍDO E TESTADO (EN e JA horizontal visualmente) |
| 7. Modo flutuante | CONCLUÍDO E TESTADO (celular, sobre o Chrome) — 4 bugs corrigidos na 0.1.2 (ver relatório §7) |
| 8. Testes, correções, APKs, documentação | CONCLUÍDO (ver `docs/RELATORIO_DE_TESTES.md`) |

## Requisitos funcionais
| RF | Situação |
|---|---|
| RF01–RF03 navegador, URL, voltar/avançar/atualizar/abas | CONCLUÍDO E TESTADO (abas: implementado, teste manual superficial) |
| RF04 ativar/desativar tradução | CONCLUÍDO E TESTADO |
| RF05 destino PT-BR | CONCLUÍDO E TESTADO |
| RF06–RF08 texto HTML: detectar, traduzir (real), restaurar | CONCLUÍDO E TESTADO |
| RF09–RF10 imagens relevantes, OCR com caixas | CONCLUÍDO E TESTADO |
| RF11 tradução de blocos OCR com contexto | PARCIAL: contexto pleno só com provedores LLM (não testados com chave real); ML Kit traduz balão a balão |
| RF12 posicionar tradução sobre a região | CONCLUÍDO E TESTADO |
| RF13 alternar original/tradução | CONCLUÍDO E TESTADO |
| RF14 original e tradução ao tocar | CONCLUÍDO E TESTADO |
| RF15 correção manual | CONCLUÍDO E TESTADO (celular) |
| RF16 cache | CONCLUÍDO E TESTADO (cache de imagem reutilizado nos testes) |
| RF17 carregamento dinâmico e rolagem | CONCLUÍDO E TESTADO (lazy loading da página de teste, comentário dinâmico) |
| RF18 apagar cache e histórico | IMPLEMENTADO, NÃO TESTADO manualmente |
| RF19 estado e erros | CONCLUÍDO E TESTADO (falha de download exibida sem fechar o app) |
| RF20 modo flutuante | CONCLUÍDO E TESTADO (celular) |

## Dependências externas
- **Modelos de tradução ML Kit** (~30 MB por idioma) são baixados dos servidores do Google na 1ª tradução de cada idioma. Depois funcionam offline.
- **Claude (Anthropic)**: requer chave de API do usuário (cobrança na conta dele) e autorização no app.
- **Servidor compatível com OpenAI**: requer servidor do usuário (ex.: LM Studio/Ollama).
- No emulador desta máquina os downloads grandes falham com frequência por erro TLS (`BAD_RECORD_MAC`, rede do host); por isso ja→pt e ko→pt não foram verificados visualmente.
- O host de desenvolvimento tem 7,7 GB de RAM: com emulador + Gradle a memória se esgota e o emulador apresenta ANRs do próprio System UI.

## Próximos passos sugeridos
1. Testar em sites de leitura que você usa e registrar a matriz de compatibilidade.
2. Testar o provedor Claude com uma chave própria.
3. Melhorar OCR de texto estilizado com contorno (ex.: "THE CITY" lido como "Cityc") e de ícones/logotipos lidos como texto no modo flutuante (ex.: logo da Wikipedia → "Wikipedia 等").
4. Modo flutuante: hoje a camada de tradução bloqueia a rolagem até ser fechada (necessário para ficar 100% opaca); avaliar fechar automaticamente ao rolar.
