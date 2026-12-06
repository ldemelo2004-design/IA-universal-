# IA Universal
Android nativo em Kotlin/Compose. Escopo: [MASTER_PROMPT.md](MASTER_PROMPT.md).
## Instalação
Abra Actions > Android APK > execução da main. O workflow baixa os pesos durante o build e tenta anexar o APK arm64 assinado de debug. Nenhum download de modelo no celular. O APK ainda depende da aprovação do build e de testes físicos; não há release publicado.
## Motores
Chat: Qwen2.5-1.5B-Instruct quantizado, LiteRT-LM, CPU. Aproximadamente 1,6 GB de pesos; primeira abertura copia do APK para armazenamento privado local, exige espaço adicional. Modelo pequeno, não equivalente aos maiores modelos de nuvem.
3D: adaptador HTTPS para motor TripoSR no computador do usuário, com imagem real e retorno GLB. Não é offline no celular. A reconstrução estima lados invisíveis; rigging e animações não estão implementados. Consulte engine/README.md.
Outros motores: pendentes até execução real. Sem serviço externo automático, sem chave embutida, sem assinatura.
## Estado
Código inicial não validado em aparelho físico. CI compila e verifica conteúdo do APK; execução de inferência e geração neural precisam de testes reais.
