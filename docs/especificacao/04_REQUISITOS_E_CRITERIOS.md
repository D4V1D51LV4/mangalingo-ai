# 04 — Requisitos e Critérios de Aceite

## Requisitos funcionais
- RF01: abrir aplicativo e acessar navegador integrado.
- RF02: navegar para URL informada pelo usuário.
- RF03: voltar, avançar, atualizar e controlar abas básicas.
- RF04: ativar/desativar tradução automática.
- RF05: selecionar idioma de destino PT-BR.
- RF06: detectar texto HTML visível.
- RF07: traduzir texto HTML usando provedor real.
- RF08: restaurar texto original.
- RF09: detectar imagens relevantes na página.
- RF10: executar OCR e obter caixas delimitadoras.
- RF11: traduzir blocos OCR com contexto.
- RF12: posicionar tradução sobre a região original.
- RF13: permitir alternar original/tradução.
- RF14: mostrar texto original e traduzido ao tocar na região.
- RF15: permitir correção manual da tradução.
- RF16: cachear resultados para evitar processamento repetido.
- RF17: tratar carregamento dinâmico e rolagem.
- RF18: permitir apagar cache e histórico.
- RF19: exibir estado e erros de processamento.
- RF20: modo flutuante opcional com consentimento e APIs oficiais Android.

## Requisitos não funcionais
- RNF01: interface não deve bloquear durante OCR/tradução.
- RNF02: processamento em background e cancelável.
- RNF03: consumo de memória controlado.
- RNF04: privacidade transparente.
- RNF05: chaves secretas não embutidas no APK.
- RNF06: arquitetura modular e testável.
- RNF07: acessibilidade e contraste adequados.
- RNF08: logs sem conteúdo sensível de leitura.
- RNF09: app recupera estado após falha de processamento.
- RNF10: build reproduzível.

## Critérios de aceite do MVP
1. Projeto compila sem erros.
2. APK instala em aparelho/emulador Android compatível.
3. Navegador abre um site HTTPS comum.
4. Tradução HTML real funciona em página de teste.
5. OCR reconhece texto de imagem em pelo menos inglês e japonês, se a biblioteca escolhida oferecer suporte verificado.
6. Tradução real é apresentada em português brasileiro.
7. Overlay fica alinhado à região detectada em uma página de teste.
8. Usuário consegue revelar o original.
9. Rolagem não causa congelamento prolongado.
10. Falhas de rede/provedor são apresentadas sem fechar o aplicativo.
11. Cache pode ser apagado.
12. APK e hash são entregues e verificados.

## Requisitos de qualidade visual
- Texto traduzido deve caber na região sempre que possível.
- Não cobrir rostos ou arte além do necessário.
- Se não couber, reduzir fonte dentro de limites, ajustar quebras ou usar cartão alternativo.
- A imagem original deve permanecer recuperável.
- Não substituir automaticamente regiões de baixa confiança.

## Classificação de estado
Cada requisito deve ser marcado como:
- CONCLUÍDO E TESTADO
- IMPLEMENTADO, NÃO TESTADO
- PARCIAL
- NÃO IMPLEMENTADO
- BLOQUEADO POR DEPENDÊNCIA EXTERNA

Não marcar “concluído” apenas porque existe uma tela ou botão.
