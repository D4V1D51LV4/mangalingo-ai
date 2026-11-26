# 05 — Plano de Testes, Build e Entrega

## Testes automatizados
- Unitários: agrupamento de linhas OCR, normalização de coordenadas, cache, seleção de idioma, ajuste tipográfico.
- Integração: provedor de tradução, persistência e pipeline OCR.
- UI: navegação, ativação/desativação, restauração do original, configurações.
- Instrumentados: WebView em aparelho/emulador, rolagem e mudança de orientação.

## Casos de teste manuais
1. Página HTML simples em inglês.
2. Página de mangá de teste com balões em inglês.
3. Página de mangá de teste com texto japonês horizontal.
4. Página com texto vertical, documentando o resultado.
5. Webtoon longo com lazy loading.
6. Imagem com balão claro e fundo simples.
7. Imagem com fundo complexo.
8. Texto muito longo para o balão.
9. Internet interrompida durante tradução.
10. Provedor sem chave/configuração.
11. Rotação da tela e alteração de zoom.
12. Rolagem rápida.
13. Desativar e reativar tradução.
14. Limpar cache.
15. Baixa confiança do OCR.

Usar páginas de teste próprias ou conteúdo cuja utilização para testes seja autorizada. Não automatizar acesso a áreas protegidas.

## Build
- Executar `./gradlew clean test`.
- Executar `./gradlew assembleDebug`.
- Se possível, executar `./gradlew assembleRelease` após configurar assinatura.
- Instalar APK em emulador/aparelho e abrir.
- Registrar saída de build e testes.
- Calcular SHA-256 do APK final.

## Entrega de arquivos
- Projeto completo em ZIP ou pasta estruturada.
- APK debug instalável.
- APK release, se assinado e viável.
- README de instalação.
- Relatório de testes.
- Matriz de compatibilidade.
- Lista de dependências e licenças.
- Instruções para configurar provedor/chave, caso necessário.

## Informações obrigatórias no relatório
- Nome e versão do app.
- `applicationId`.
- `minSdk` e `targetSdk`.
- Versão do Kotlin, Gradle e Android Gradle Plugin.
- Caminho real do APK.
- Tamanho do APK.
- SHA-256 calculado.
- Dispositivo/emulador e versão Android testados.
- Testes executados e resultados.
- Funcionalidades parciais e limitações conhecidas.

## Regra de honestidade
Não alegar que o APK foi criado se não existir. Não fornecer link fictício. Não declarar teste como aprovado sem execução. Se não houver Android SDK, Gradle ou ambiente de build disponível, entregar código-fonte completo e instruções exatas para compilar localmente, identificando o APK como pendente.
