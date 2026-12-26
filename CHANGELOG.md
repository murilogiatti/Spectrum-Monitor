# Changelog

Todas as mudanças relevantes do Spectrum Monitor serão registradas neste arquivo.

O formato segue a ideia do Keep a Changelog. Prévias experimentais são identificadas explicitamente.

## Não lançado

## 1.0.1-preview

### Adicionado

- Aplicativo Android em Kotlin e Jetpack Compose para monitorar redes Wi-Fi e dispositivos Bluetooth próximos.
- Gráficos de canais, recomendação local de canais e análise de coexistência em 2,4 GHz.
- Diagnóstico da conexão atual, benchmark de rede local com iperf3 e modo Peer LAN.
- Calculadora de desempenho Wi-Fi.
- Histórico de sessões com exportação em CSV, JSON e PDF e anonimização opcional de endereços.
- Interface em português do Brasil e inglês.
- README com recursos, permissões, privacidade, limites das medições e instruções de compilação.
- Licença MIT, guia de contribuição e política de segurança.

### Observações

- Primeira prévia de teste: APK de depuração isolado da edição original, checksum SHA-256 e assinatura de depuração efêmera. Não é atualização da edição existente. Exporte os dados da prévia antes de substituí-la.
- Migração Room 3→4 preserva sessões, observações, eventos e benchmarks; teste automatizado cobre migração e reabertura. Versões 1 e 2 não têm migração verificada.
- Os recursos que dependem dos rádios Wi-Fi e Bluetooth ainda precisam de validação completa em aparelhos reais.
