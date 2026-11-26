# 01 — Contexto e Visão do Produto

## Nome
MangaLingo AI

## Descrição
Aplicativo Android de tradução ativa para leitura de mangás, manhwas, webtoons e quadrinhos hospedados em páginas web. O usuário abre um capítulo e recebe a tradução em português brasileiro diretamente na área de leitura, sem copiar e colar balões ou alternar constantemente entre aplicativos.

## Problema a resolver
Grande parte do conteúdo disponível em sites de leitura está em inglês, japonês, coreano, chinês ou outros idiomas. Tradutores convencionais exigem ações manuais e frequentemente não preservam a experiência de leitura. O produto deve automatizar a identificação e tradução de textos, mantendo o posicionamento visual o mais próximo possível do original.

## Experiência ideal
1. Abrir o MangaLingo AI.
2. Acessar um site pelo navegador integrado ou selecionar o modo flutuante.
3. Abrir um capítulo.
4. Ativar “Tradução automática”.
5. Escolher português brasileiro como idioma de destino.
6. Rolar a página normalmente.
7. O aplicativo detecta conteúdo novo, processa os textos e mostra as traduções.
8. O usuário pode tocar em um balão para ver original, tradução, editar ou reportar erro.

## Idiomas prioritários
- Inglês
- Japonês
- Coreano
- Chinês simplificado e tradicional, se tecnicamente suportado pelo mecanismo escolhido
- Espanhol
- Francês
- Português como idioma de origem, quando necessário

Idioma de destino inicial: português brasileiro. Preparar arquitetura para outros destinos futuramente.

## Princípios de produto
- Tradução automática e contínua, não uma ferramenta de copiar/colar.
- Preservar quadros, imagens, ordem de leitura e rolagem.
- Evitar cobrir rostos, desenhos ou elementos importantes.
- Permitir exibir o original rapidamente.
- Não enviar páginas ou imagens para servidores sem informar o usuário e obter consentimento adequado.
- Oferecer processamento local quando possível e serviços remotos opcionais quando necessário.
- Não exigir conta para o modo básico, salvo necessidade técnica claramente justificada.

## Modos de operação

### A. Navegador integrado — prioridade máxima
Navegador dentro do aplicativo, baseado em Android WebView ou solução equivalente. Permite controlar DOM, detectar imagens, observar carregamento e inserir camadas de tradução. Textos HTML podem ser substituídos diretamente. Textos desenhados dentro de imagens exigem OCR e composição visual.

### B. Modo flutuante — prioridade secundária
Captura do conteúdo visível por MediaProjection, OCR e camada de sobreposição autorizada pelo usuário. Deve funcionar apenas após consentimento explícito e respeitar as restrições do Android. Não prometer alteração real do DOM de outros navegadores. A tradução pode ser apresentada como camada visual posicionada sobre a tela.

## Escopo do MVP
- Aplicativo Android funcional.
- Navegador integrado.
- Navegação até sites de leitura.
- Detecção de texto HTML.
- OCR de texto em imagens.
- Tradução automática para PT-BR.
- Camada visual de tradução sobre imagens.
- Configurações de idioma, qualidade e desempenho.
- Controles para pausar, retomar, mostrar original e corrigir tradução.
- Histórico local básico de capítulos/páginas processados, sem armazenar conteúdo protegido desnecessariamente.
- APK debug instalável e, se possível, APK release assinado com chave de teste claramente identificada.

## Fora do escopo inicial
- Hospedar, distribuir ou baixar capítulos de terceiros.
- Contornar paywalls, DRM, autenticação ou restrições técnicas dos sites.
- Prometer compatibilidade universal com todos os sites.
- Tradução perfeita de caligrafia, texto vertical complexo ou imagens de baixa resolução.
- Publicação automática na Play Store.
