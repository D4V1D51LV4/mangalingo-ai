# STATUS DO PROJETO — MangaLingo AI

Última atualização: 2026-11-27 — versão **0.1.0** (sessão de desenvolvimento 1)

## Entrega
| Item | Valor |
|---|---|
| Nome / versão | MangaLingo AI 0.1.0 (versionCode 1) |
| applicationId | `com.mangalingo.ai` (debug: `com.mangalingo.ai.debug`) |
| minSdk / targetSdk / compileSdk | 26 / 36 / 36 |
| Kotlin / Gradle / AGP | 2.2.20 / 8.13 / 8.13.2 |
| Assinatura release | chave de TESTE `keystore/mangalingo-test.keystore` (CN "MangaLingo AI TEST KEY - NAO USAR EM PRODUCAO"), esquema v2 verificado com apksigner |

APKs em `entrega/` (gerados por `./gradlew clean test assembleDebug assembleRelease`, hashes calculados sobre os arquivos finais):

| Arquivo | Tamanho | SHA-256 |
|---|---|---|
| `MangaLingoAI-0.1.0-arm64-v8a-release.apk` (**recomendado para celular**) | 55,5 MB | `652eb199aba69c89b22316cef62320b87b610aa9b12e172c2fd20ae93a7f6566` |
| `MangaLingoAI-0.1.0-armeabi-v7a-release.apk` | 46,5 MB | `547c6451a72a860f7b50d989d0740840240cd352c0dbe05883e8814dc1fa1f29` |
| `MangaLingoAI-0.1.0-x86_64-release.apk` | 57,3 MB | `fa6605e854f3dbca2493fc4346b4f004b55f7650c9237648053a4b38ba752b70` |
| `MangaLingoAI-0.1.0-universal-release.apk` | 131,5 MB | `bccbfcb0e9bb3421731ee70eebf8c0c924f7fe4ad6cdbbbb8742e22b8084987a` |
| `MangaLingoAI-0.1.0-universal-debug.apk` | 142,1 MB | `4ad7b92aafd8f2c4c68b6c6820843e1edcb61c2bfc81fee49769bb58cb1ff412` |

Instalação validada: APK debug x86_64 e APK **release x86_64 final** instalados e abertos no emulador Android 16 (API 36).
Não houve aparelho físico conectado; o APK arm64 não foi instalado em celular real nesta sessão.

## Etapas
| Etapa | Situação |
|---|---|
| 1. Auditoria, arquitetura, projeto Gradle (`:core` + `:app`) | CONCLUÍDA |
| 2. Navegador integrado (abas, favoritos, histórico, segurança) | CONCLUÍDO E TESTADO (emulador) |
| 3. Tradução automática de HTML (ML Kit on-device) | CONCLUÍDO E TESTADO (Wikipedia + página de teste) |
| 4. OCR JA/EN/KO (+ZH), balões, ordem de leitura, texto vertical | CONCLUÍDO E TESTADO (testes instrumentados) |
| 5. Tradução contextual (provedores Claude / OpenAI-compatível) | IMPLEMENTADO; OpenAI-compat testado com servidor simulado; Claude NÃO TESTADO (requer chave do usuário) |
| 6. Substituição visual (inpainting local, cartão, ajuste de fonte) | CONCLUÍDO E TESTADO (EN e JA horizontal visualmente) |
| 7. Modo flutuante | PARCIAL: consentimento, permissões, MediaProjection e serviço em primeiro plano verificados; botão/tradução sobre outros apps não verificados (emulador instável) |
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
| RF15 correção manual | IMPLEMENTADO, NÃO TESTADO manualmente |
| RF16 cache | CONCLUÍDO E TESTADO (cache de imagem reutilizado nos testes) |
| RF17 carregamento dinâmico e rolagem | CONCLUÍDO E TESTADO (lazy loading da página de teste, comentário dinâmico) |
| RF18 apagar cache e histórico | IMPLEMENTADO, NÃO TESTADO manualmente |
| RF19 estado e erros | CONCLUÍDO E TESTADO (falha de download exibida sem fechar o app) |
| RF20 modo flutuante | PARCIAL (ver etapa 7) |

## Dependências externas
- **Modelos de tradução ML Kit** (~30 MB por idioma) são baixados dos servidores do Google na 1ª tradução de cada idioma. Depois funcionam offline.
- **Claude (Anthropic)**: requer chave de API do usuário (cobrança na conta dele) e autorização no app.
- **Servidor compatível com OpenAI**: requer servidor do usuário (ex.: LM Studio/Ollama).
- No emulador desta máquina os downloads grandes falham com frequência por erro TLS (`BAD_RECORD_MAC`, rede do host); por isso ja→pt e ko→pt não foram verificados visualmente.
- O host de desenvolvimento tem 7,7 GB de RAM: com emulador + Gradle a memória se esgota e o emulador apresenta ANRs do próprio System UI.

## Próximos passos sugeridos
1. Instalar `entrega/MangaLingoAI-0.1.0-arm64-v8a-release.apk` no celular e seguir o roteiro em `docs/RELATORIO_DE_TESTES.md` §6.
2. Medir desempenho real de OCR/tradução no aparelho.
3. Validar o modo flutuante no celular.
4. Testar o provedor Claude com uma chave própria.
5. Testar em sites de leitura usados pelo usuário e ajustar a matriz de compatibilidade.
