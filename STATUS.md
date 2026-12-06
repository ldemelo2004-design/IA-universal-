# Status verificável
- Android Kotlin/Compose: código criado; compilação depende de CI.
- Qwen local: adaptador LiteRT-LM e empacotamento configurados; inferência não testada.
- Reconstrução real image-to-3D: cliente HTTPS e servidor TripoSR implementados; pipeline não testado em GPU. Nenhuma malha simulada.
- Biblioteca e exportação Android SAF: implementadas, não testadas em aparelho.
- Imagem, vídeo, música, voz, rigging, animação, preview GLB, documentos, fluxos, projetos completos: pendentes. Não anunciar como disponíveis.
- Licenças e manifesto imutável de pesos: pendentes de revisão; CI verifica hash do arquivo baixado contra conteúdo do APK, não contra hash oficial fixado.

## Atualização 0.2
- Corrigido o DSL JVM removido no Kotlin 2.4.0 (segundo build).
- OCR latino e classificação neural de imagens: ML Kit com dependências incorporadas (não download via Play Services).
- Editor local: rotação, filtro P&B, restaurar e PNG; texto editável e PDF paginado, exportáveis na Biblioteca.
- Todos os novos recursos permanecem não testados em dispositivo. Geração neural de imagens, música, vídeo e reconstrução neural 3D offline continuam pendentes.
