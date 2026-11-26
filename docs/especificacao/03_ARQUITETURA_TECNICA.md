# 03 — Arquitetura Técnica e Decisões

## Plataforma
Android nativo com Kotlin + Jetpack Compose. WebView para navegador integrado. Gradle Kotlin DSL. Min SDK e versões de dependências definidos após verificar compatibilidade e documentados.

## Componentes
### UI
Compose: Home, Browser, TranslationControls, Settings, TranslationInspector e History.

### Browser Engine
WebView com:
- JavaScript habilitado somente conforme necessidade do navegador.
- `addJavascriptInterface` restrito a uma interface mínima e validada.
- Comunicação de mensagens com origem validada.
- Injeção de script para leitura DOM, observação de mutações e renderização de overlays.
- Lista de exclusões para inputs, scripts, menus e controles.

### OCR Engine
Abstração `TextRecognizer` que recebe bitmap e retorna:
- texto reconhecido;
- bounding box;
- confiança;
- idioma/orientação quando disponível;
- identificador da imagem e coordenadas normalizadas.

Validar previamente os idiomas suportados pela versão da biblioteca. Não confiar apenas na detecção automática de idioma.

### Translation Engine
Contrato independente de provedor:
- `translate(text, sourceLanguage, targetLanguage, context)`
- lote de textos;
- cancelamento;
- timeout/retry;
- cache;
- tratamento de limite/custo;
- glossário e memória de tradução.

Nunca colocar API key fixa no código distribuído. Para MVP, oferecer provedor local ou backend/provedor configurado pelo usuário, com documentação.

### Image Processing
Pipeline imutável: manter imagem original e gerar uma cópia processada. Componentes:
- normalização de escala;
- criação de máscara a partir das caixas OCR;
- classificação simples da região (balão/fundo);
- restauração/inpainting experimental;
- renderização de texto traduzido;
- fallback para overlay translúcido quando a restauração for ruim.

Não apagar texto com retângulos opacos como solução universal. Isso é aceitável apenas como fallback claramente identificado e com opção de desativar.

### Cache e persistência
Room ou DataStore:
- preferências;
- cache de traduções;
- metadados de processamento;
- favoritos/histórico opcional.
Cache de imagens limitado por tamanho/tempo e apagável pelo usuário. Evitar persistir páginas completas.

## Fluxo de processamento
1. WebView carrega página.
2. Detector identifica texto DOM e imagens relevantes.
3. DOM: extrair texto visível e contexto mínimo.
4. Imagens: selecionar as visíveis e próximas.
5. OCR retorna regiões.
6. Agrupar linhas e balões.
7. Traduzir em lote com contexto.
8. Criar camada DOM/canvas alinhada ao elemento original ou imagem processada.
9. Atualizar após rolagem/redimensionamento/lazy load.
10. Guardar referência ao original e permitir restauração.

## Coordenadas
Padronizar coordenadas normalizadas (0..1) relativas à imagem de origem. Converter para coordenadas CSS/viewport levando em conta escala, zoom, devicePixelRatio, rolagem e transformação do elemento. Recalcular ao redimensionar. Testar em imagens responsivas e webtoons de altura longa.

## Estratégia de substituição
- HTML: substituição do nó de texto e restauração.
- Imagem: overlay posicionado; inpainting apenas em cópia derivada.
- Canvas/ conteúdo protegido: fallback por captura e overlay se permitido.
- Baixa confiança: não substituir automaticamente.

## Limitações conhecidas a tratar
- Balões com texto artístico, manuscrito, efeitos sonoros e texto vertical.
- Fundos complexos e balões sem contorno.
- Traduções mais longas que o original.
- Imagens divididas em tiles.
- Lazy loading e conteúdo que muda durante a rolagem.
- Sites com CSP, canvas, Shadow DOM ou bloqueios de automação.
- Restrições do Android para captura e sobreposição de outros apps.
- Custos/limites de provedores de tradução.

## Estratégia de compatibilidade
Manter uma matriz de testes com sites públicos de demonstração e páginas de teste próprias. Não depender de um único site. Não automatizar login nem contornar bloqueios. Informar que compatibilidade pode variar por site.
