# Spectrum Monitor

Aplicativo Android para monitorar redes Wi-Fi e dispositivos Bluetooth próximos, diagnosticar a conexão atual e registrar sessões de medição no próprio aparelho.

O Spectrum Monitor foi pensado para uso local: não exige conta, não depende de um serviço de nuvem para analisar os dados e não usa IA durante a execução. As medições vêm das APIs de Wi-Fi e Bluetooth do Android e dos testes de rede local iniciados pelo usuário.

> **Estado atual:** protótipo em desenvolvimento. As prévias de teste podem ser obtidas em [Releases](https://github.com/murilogiatti/Spectrum-Monitor/releases); nenhuma é uma versão estável. Os recursos de rádio dependem do hardware e das permissões do aparelho e ainda precisam de validação completa em dispositivos reais.

## O que o aplicativo faz

### Visão geral e Wi-Fi

- Lista redes Wi-Fi próximas com SSID, BSSID, fabricante estimado pelo OUI, frequência, banda, canal, largura do canal, intensidade do sinal, padrão Wi-Fi e tipo de segurança.
- Mostra gráficos de ocupação por banda para 2,4 GHz, 5 GHz e 6 GHz, conforme o suporte do aparelho.
- Recomenda canais com base nas redes detectadas, na sobreposição entre canais e no domínio regulatório selecionado.
- Analisa a coexistência entre Wi-Fi e Bluetooth na banda de 2,4 GHz.
- Informa quando os resultados vieram do cache e quando o limite de varreduras do Android foi atingido.

### Bluetooth

- Separa dispositivos Bluetooth Classic e Bluetooth Low Energy (BLE).
- Mostra RSSI, fabricante, categoria estimada, status de pareamento, UUIDs de serviços e dados públicos de advertising quando o Android os disponibiliza.
- Permite filtrar os dispositivos detectados.
- Identifica endereços aleatórios ou rotativos para evitar que sejam tratados como aparelhos físicos distintos sem ressalva.

### Diagnóstico e rede local

- Mostra dados da conexão atual, como IP local, gateway, DNS, canal, frequência e taxas PHY de transmissão e recepção.
- Testa a latência até o gateway.
- Executa benchmark de rede local com iperf3 em TCP e UDP.
- Inclui um modo Peer LAN para testar a transferência entre dois aparelhos com o Spectrum Monitor na mesma rede local.
- Calcula estimativas de desempenho Wi-Fi para diferentes topologias de rede.

Os testes de transferência só começam quando o usuário informa um destino e inicia o teste. Use apenas equipamentos da sua rede local ou equipamentos que você tenha autorização para testar.

### Histórico e relatórios

- Registra sessões de monitoramento com observações de Wi-Fi e Bluetooth ao longo do tempo.
- Permite monitoramento em segundo plano com notificação visível e ação para encerrar a sessão.
- Exporta relatórios em CSV, JSON e PDF pelo seletor de arquivos do Android.
- Oferece anonimização opcional de endereços MAC, BSSID e Bluetooth na exportação.
- Permite apagar os dados de sessões e benchmarks armazenados pelo aplicativo.

## Privacidade e permissões

As sessões, observações e preferências são armazenadas localmente com Room e DataStore. A exportação só acontece quando o usuário escolhe um destino. Como o backup do Android está habilitado no manifesto, os dados locais também ficam sujeitos às regras de backup configuradas no aparelho e na conta do usuário.

Nas dependências ativas atuais não há SDK de anúncios ou telemetria. A comunicação de rede é usada nos testes de latência e benchmark contra o destino informado pelo usuário. O servidor Peer LAN só escuta na rede local quando o usuário o ativa manualmente; desative-o ao terminar o teste e use-o apenas em redes confiáveis.

Permissões solicitadas e motivo de cada uma:

- **Localização aproximada e precisa:** o Android exige essa permissão em várias versões para liberar resultados de varredura Wi-Fi e descoberta Bluetooth. O aplicativo não coleta coordenadas GPS.
- **Dispositivos Wi-Fi próximos:** usada no Android 13 e versões posteriores para varredura Wi-Fi, declarada com `neverForLocation`.
- **Bluetooth Scan e Connect:** usadas para descobrir dispositivos Classic e BLE e ler informações públicas de advertising. O aplicativo não faz pareamento automático.
- **Estado e alteração do Wi-Fi:** usadas para ler a conexão, iniciar varreduras e obter diagnósticos.
- **Internet e estado da rede:** usadas nos testes de latência e benchmark de rede local.
- **Notificações e serviço em primeiro plano:** usadas somente nas sessões de monitoramento em segundo plano iniciadas pelo usuário.

## Limites das medições

O Spectrum Monitor não substitui um analisador profissional de espectro de radiofrequência.

- Os gráficos são montados a partir das redes Wi-Fi detectadas pelo Android. Eles não medem diretamente todo o ruído de RF nem a ocupação real de airtime do canal.
- As recomendações de canal são estimativas baseadas em intensidade, sobreposição e histórico das redes observadas.
- Bandas, canais, larguras, padrões Wi-Fi e informações de Bluetooth variam conforme o aparelho, o chip de rádio, a versão do Android e a regulamentação local.
- O Android limita a frequência das varreduras Wi-Fi. Entre uma varredura e outra, o aplicativo pode mostrar resultados em cache.
- Fabricante e categoria de dispositivos Bluetooth podem ser inferidos a partir de OUI, UUIDs e dados de advertising. Endereços rotativos dificultam identificar um mesmo aparelho ao longo do tempo.
- A taxa PHY negociada pelo Wi-Fi não é a velocidade real de transferência. A calculadora apresenta estimativas matemáticas, não uma promessa de throughput.
- O benchmark depende do servidor, do outro aparelho, da rede e da contenção do canal no momento do teste.

## Tecnologias

- Kotlin
- Jetpack Compose e Material 3
- Arquitetura MVVM com Coroutines e StateFlow
- Room para sessões e observações
- DataStore para preferências
- Gradle Wrapper 9.3.1
- Android Gradle Plugin 9.1.1
- Kotlin 2.4.21
- `minSdk` 24
- `compileSdk` e `targetSdk` 37
- Versão atual do aplicativo: 1.0.1 (`versionCode` 2)
- Idiomas da interface: português do Brasil e inglês

## Como compilar

### Requisitos

- Android Studio atualizado ou outro ambiente compatível com o Android Gradle Plugin 9.1.1
- JDK compatível com a versão do Android Gradle Plugin usada no projeto
- Android SDK com a API 37 instalada
- Um aparelho Android real para validar Wi-Fi, Bluetooth e benchmark. O emulador não representa os rádios de um telefone.

### APK de depuração

```bash
git clone https://github.com/murilogiatti/Spectrum-Monitor.git
cd Spectrum-Monitor
./gradlew test
./gradlew assembleDebug
```

No Windows, use `gradlew.bat` no lugar de `./gradlew`.

O APK de depuração é gerado em:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Com um aparelho conectado e a depuração USB ativada, ele pode ser instalado com:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### APK de lançamento

A assinatura de lançamento usa uma chave externa ao repositório. Configure estas variáveis de ambiente antes de compilar:

- `KEYSTORE_PATH`: caminho para o arquivo `.jks`
- `STORE_PASSWORD`: senha do keystore
- `KEY_PASSWORD`: senha da chave

O alias esperado pelo projeto é `upload`. Se `KEYSTORE_PATH` não for definido, o Gradle procura `my-upload-key.jks` na raiz do projeto.

```bash
./gradlew assembleRelease
```

Nunca envie keystore, senhas ou arquivos `.env` com segredos para o GitHub.

## Estrutura do projeto

```text
app/src/main/java/com/example/
├── data/
│   ├── db/             # Room: entidades, DAO e banco de dados
│   ├── export/         # Relatórios CSV, JSON e PDF
│   ├── hardware/       # Wi-Fi, Bluetooth, permissões e diagnóstico
│   ├── network/        # Benchmark LAN, iperf3 e Peer LAN
│   ├── preferences/    # Preferências com DataStore
│   └── repository/     # Acesso e consolidação dos dados
├── domain/
│   ├── engine/         # Canais, coexistência, OUI e cálculos
│   └── model/          # Modelos usados pelo aplicativo
├── service/            # Serviço de monitoramento em segundo plano
└── ui/
    ├── components/     # Componentes e gráficos
    ├── screens/        # Visão geral, Wi-Fi, Bluetooth, diagnóstico e histórico
    ├── theme/          # Tema Material 3
    └── viewmodel/      # Estado e ações da interface
```

## Testes

Os testes unitários atuais cobrem cálculos de canal e banda, identificação de canais DFS e PSC, consulta de OUI, anonimização de endereços, recomendação de canais, calculadora de desempenho, limite de varreduras, coexistência em 2,4 GHz, estatísticas de latência e exportação CSV e JSON.

```bash
./gradlew test
```

Esses testes não validam os rádios Wi-Fi e Bluetooth de um aparelho real, o benchmark contra um servidor iperf3 real nem a exportação em diferentes versões do Android.

## Prévia de teste via GitHub Releases

Os APKs das prévias são builds de depuração, instalados separadamente com o sufixo de pacote `.preview`. A assinatura de depuração é gerada de forma efêmera no CI: outra prévia pode exigir desinstalar apenas a edição de prévia (exporte seus dados antes). Não desinstale a edição original. O arquivo SHA256SUMS permite verificar a integridade do download. Os testes automatizados incluem a migração Room 3→4 com dados sintéticos; não substituem testes em aparelhos reais.

## Pendências antes de uma versão estável

- Validar varredura Wi-Fi, Bluetooth Classic e BLE, benchmark, serviço em segundo plano e exportações em aparelhos reais.
- Definir o `applicationId` definitivo. O valor atual, `com.aistudio.spectrummonitor.rxkfqt`, foi gerado pelo Google AI Studio.
- Substituir o namespace e o pacote `com.example`, herdados do modelo inicial.
- Confirmar o suporte mínimo pretendido. O código atual usa `minSdk` 24, mas as versões antigas do Android ainda precisam ser testadas ou o mínimo deve ser elevado.
- Revisar as regras de backup e extração de dados e publicar uma política de privacidade.
- Remover ou justificar plugins e dependências comentadas herdadas do modelo inicial, sem quebrar a sincronização com o Google AI Studio.
- Ativar e testar minificação e ofuscação no build de lançamento.
- Publicar APK ou AAB assinado em uma release, com notas da versão e checksum, quando houver uma versão pronta para distribuição.

## Licença

Este projeto é distribuído sob a [licença MIT](LICENSE).
