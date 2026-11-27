# Relatório de testes — MangaLingo AI 0.1.2

Data: 2026-11-26/27. Ambiente: Windows 11, JBR 21.0.7, Gradle 8.13, AGP 8.13.2, Kotlin 2.2.20.
Dispositivo de teste: emulador AVD `MangaLingo_API36` — Android 16 (API 36), x86_64, imagem Google Play.
Aparelho físico (2026-11-27): Xiaomi Redmi 13C (23100RN82L), Android 15, HyperOS 2, arm64 — ver §7.

## 1. Testes automatizados

| Suíte | Tipo | Casos | Resultado |
|---|---|---|---|
| `core` — BubbleGrouperTest | unitário JVM | 4 | aprovado |
| `core` — LayoutTest (ordem de leitura, coordenadas, faixas, ajuste tipográfico, PageAnalyzer) | unitário JVM | 7 | aprovado |
| `core` — TextUtilsTest | unitário JVM | 6 | aprovado |
| `core` — TranslationCoreTest (cache, glossário, prompt/parse LLM, idiomas) | unitário JVM | 6 | aprovado |
| `core` — InpainterTest (balão liso, fundo complexo, gradiente) | unitário JVM | 3 | aprovado |
| `core` — ColumnSplitterTest | unitário JVM | 1 | aprovado |
| `app` — UrlUtilsTest, AlignResultsTest | unitário JVM | 7 | aprovado (debug e release) |
| `app` — OpenAiCompatibleTranslatorTest (servidor HTTP simulado) | integração | 3 | aprovado |
| `app` — OcrInstrumentedTest (ML Kit real: EN, JA horizontal+vertical, KO webtoon) | instrumentado (emulador) | 3 | aprovado |
| `app` — BrowserFlowInstrumentedTest (página de teste → OCR/tradução → mostrar original) | instrumentado (emulador) | 1 | aprovado* |

\* Na execução registrada, o resultado da imagem EN veio do cache em disco de uma execução anterior (o fluxo de
cache, tradução HTML, contadores e alternância de original foram exercitados; o OCR desta imagem não).

Comandos: `./gradlew clean test` e `./gradlew connectedDebugAndroidTest`.

## 2. Testes manuais (emulador)

| # | Caso | Resultado |
|---|---|---|
| 1 | Página HTML em inglês (Wikipedia "Manga", HTTPS) | Traduzida para PT-BR preservando links/estrutura (ML Kit en→pt). |
| 2 | Mangá de teste com balões em inglês | 5 balões detectados, texto removido e traduzido dentro dos balões. |
| 3 | Japonês horizontal | Traduzido corretamente ("É muito bom tempo hoje!", "Vamos para a escola juntos."). |
| 4 | Texto vertical japonês | OCR bruto do ML Kit misturava colunas; após refinamento por colunas: "本当にありがとう" em 1 bloco (teste instrumentado). Renderização final com tradução não verificada visualmente porque o download do modelo ja→pt falhou na última execução (rede do emulador). |
| 5 | Webtoon longo (720×3600, coreano) | OCR + agrupamento: 4 balões corretos (teste instrumentado). Tradução ko→pt não verificada (download de modelo). |
| 6 | Balão claro e fundo simples | Restauração local sem resíduos visíveis relevantes. |
| 7 | Fundo complexo | Modo cartão aplicado automaticamente. |
| 8 | Texto longo para o balão | Fonte reduzida por busca binária; sem quebra no meio de palavras. |
| 9 | Internet falhando durante download do modelo | OCR exibido com caixas tracejadas, erro claro na barra de estado, app não fechou. |
| 10 | Provedor sem chave | Coberto por código (mensagem "Configure sua chave…"); não exercitado manualmente com Claude. |
| 13 | Desativar/reativar e mostrar original | Alterna imagem e HTML nos dois sentidos. |
| 14 | Limpar cache | Implementado nas Configurações; não exercitado manualmente. |
| 15 | Baixa confiança | Coberto por teste unitário (bloco sinalizado e não substituído). |
| — | Toque no balão | Painel com original, tradução editável, salvar correção, reportar erro. |
| — | Modo flutuante | Diálogo, permissões, captura e serviço verificados no emulador; a tradução sobre outros apps foi verificada no celular (§7). |
| 11, 12 | Rotação / rolagem rápida | Não testados de forma conclusiva no emulador lento. |

## 3. Desempenho medido (emulador, build debug, host com RAM esgotada)
- OCR ML Kit de uma página 800×1180: 2,4 s em teste isolado; 14–47 s dentro do app com o emulador sob pressão de memória (a chamada do próprio ML Kit respondeu por ~14 s).
- Tradução ML Kit en→pt de 5 balões com modelo presente: 87 ms – 1,1 s.
- Inpainting de 5 balões: 3,6 s (debug) após remover alocações por pixel (antes: 19,5 s com pausas de GC).
- Esses números não representam um celular real; recomenda-se medir no aparelho.

## 4. Problemas encontrados e corrigidos durante os testes
1. Botão "Pausar" espremido na barra inferior → layout reorganizado.
2. Download de modelo podia travar indefinidamente → timeout de 4 min e mensagem de progresso.
3. `downloadModelIfNeeded` consultava a rede mesmo com modelo presente (quebrava uso offline) → verificação local antes.
4. Falha de tradução descartava o OCR → OCR exibido mesmo sem tradução, com erro claro.
5. Colunas verticais japonesas misturadas → refinamento por separação de colunas.
6. Reconhecedor fixado por página (página JA lida como latim) → escolha por imagem.
7. Inpainting com uma alocação por pixel causando pausas de GC → arrays primitivos.
8. Resíduos do texto original e cortes de letras → máscara mais ampla e margem maior.
9. Palavras quebradas no meio ("Gr/aç/as") → ajuste de fonte sem quebra dentro de palavras.
10. Idioma errado no painel do balão (afetaria a chave de correções) → idioma por imagem.
11. Erros de OCR com acentos em inglês ("CITÝ") → remoção de diacríticos para origem EN.
12. Título "Favoritos" invisível no tema escuro → Surface com cor de conteúdo.

## 5. Matriz de compatibilidade (verificada)
| Conteúdo | Situação |
|---|---|
| Página de teste embutida (imagens same-origin via canvas) | Funciona |
| Wikipedia (HTML, HTTPS) | Tradução HTML funciona |
| Sites reais de leitura de mangá | Não testados nesta sessão (por escolha: sem acesso a conteúdo de terceiros). O app suporta download com Referer/cookies e fallback por captura da área visível. |

## 6. Roteiro de teste no celular
1. Instale o APK `arm64-v8a`. 2. Abra → Página de teste (use Wi‑Fi; 1ª vez baixa modelos).
3. Role até o fim: EN, JA (incluindo vertical) e webtoon KO devem ser traduzidos.
4. Toque num balão → corrija → confira a correção aplicada. 5. Olho → original; de novo → tradução.
6. Abra um site seu de leitura e verifique; se uma imagem mostrar erro, use "Refazer OCR".
7. Modo flutuante: Início → Modo flutuante → permitir → abrir outro app → tocar no botão "文A".

## 7. Testes no celular real — Redmi 13C, Android 15 (versões 0.1.1 e 0.1.2)
| Caso | Resultado |
|---|---|
| Instalação do APK release arm64 | OK (após ligar "Instalar via USB"); atualização 0.1.0 → 0.1.1 preservou modelos e correções |
| Página EN (5 balões) + HTML | Traduzida; primeira abertura incluindo download do modelo en→pt < 16 s |
| Japonês horizontal | "É muito bom tempo hoje!", "Vamos para a escola juntos." |
| Japonês vertical | "本当にありがとう" → "Muito obrigado" no balão |
| Webtoon coreano 720×3600 | 4 balões traduzidos ("Não se preocupe. Eu vou te ajudar.", "Podemos nos encontrar novamente?") |
| Conteúdo dinâmico | Comentário inserido após 3 s traduzido |
| Toque no balão | Painel com "Original (Coreano)" correto |
| Correção manual | Aplicada imediatamente e reaplicada após recarregar a página |
| Rotação | Sem reiniciar; overlay realinhado e fonte reajustada |
| Desempenho sem cache | EN + JA (8 balões) concluídos em ≤ 3,7 s após "Refazer OCR" |
| Modo flutuante sobre o Chrome (0.1.2) | Wikipedia em inglês traduzida para PT-BR sobre a tela, alinhada e opaca, em ~4 s |
| Modo flutuante — tela já em PT | Aviso "O texto desta tela já está no idioma de destino" (sem caixas vazias) |
| Modo flutuante — fechar/encerrar | Toque na camada fecha a tradução sem acionar o app abaixo; toque longo no botão encerra serviço e captura |
| Testes instrumentados | Não executáveis na HyperOS: o executor não consegue abrir a Activity em segundo plano |

Bugs encontrados no celular e corrigidos na 0.1.1:
13. "Refazer OCR" não zerava os contadores de imagens/balões.
14. Em paisagem as barras ocupavam ~60% da altura → status e controles numa única linha.

Bugs do modo flutuante encontrados no celular e corrigidos na 0.1.2:
15. Captura de "um único app": no Android 14+ o diálogo oferecia "Um único app" e a projeção espelhava só a tarefa do próprio MangaLingo (o botão "traduzia" a tela inicial do app). → captura pedida com `MediaProjectionConfig.createConfigForDefaultDisplay()` (somente tela cheia).
16. Quadro velho: o `ImageReader` (fila de 2) não era drenado, e `acquireLatestImage()` podia devolver uma tela antiga. → leitor consumido continuamente; usa-se apenas um quadro produzido depois de esconder o botão.
17. Caixas vazias para texto já em português e erro de tradução não exibido → blocos sem tradução não são desenhados; aviso e erro mostrados.
18. Tradução semitransparente: o Android 12+ força opacidade 0,8 em sobreposições que deixam o toque passar, e o original aparecia por baixo. → camada opaca e tocável; um toque fecha a tradução.
19. A HyperOS reinicia o app ao conceder "sobrepor a outros apps", perdendo o fluxo de consentimento. → o fluxo é retomado automaticamente ao voltar (estado salvo + marca persistente). *Correção compilada, mas não reexercitada no aparelho (a permissão já estava concedida).*
