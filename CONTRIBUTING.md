# Como contribuir

Obrigado pelo interesse no Spectrum Monitor. O projeto ainda é um protótipo, então relatos de teste em aparelhos reais são especialmente úteis.

## Antes de abrir uma issue

- Verifique se já existe uma issue sobre o mesmo problema.
- Informe o modelo do aparelho, a versão do Android e a versão do aplicativo.
- Descreva o que você fez, o que esperava e o que aconteceu.
- Ao relatar problemas de Wi-Fi ou Bluetooth, informe a banda e o tipo de dispositivo, sem publicar dados pessoais.

Não envie senhas, chaves de assinatura, endereços MAC ou BSSID reais, nomes de redes privadas, relatórios exportados sem anonimização nem capturas com informações pessoais. Use dados fictícios ou anonimizados nos exemplos.

## Mudanças no código

1. Faça um fork do repositório e crie uma branch para a mudança.
2. Mantenha a alteração focada em um problema ou recurso por vez.
3. Preserve o funcionamento local e offline do aplicativo. Não adicione telemetria, anúncios, login obrigatório ou envio de dados sem discutir antes em uma issue.
4. Atualize o README quando a mudança alterar permissões, privacidade, compilação ou comportamento visível.
5. Rode os testes unitários antes de enviar o pull request:

```bash
./gradlew test
```

Recursos de Wi-Fi, Bluetooth, benchmark e serviço em segundo plano também precisam de teste em aparelho real quando a mudança tocar essas áreas. Descreva no pull request em quais aparelhos e versões do Android o teste foi feito.

## Licença das contribuições

Ao enviar uma contribuição, você concorda que ela será distribuída sob a licença MIT do projeto.
