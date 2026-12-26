# 🤖 AGENTS_PT-BR.md — Manual de Arquitetura Técnica e Manutenção para Agentes de IA

> **Público-alvo:** Este documento foi desenvolvido para Agentes Autônomos de Código baseados em IA (como Google Antigravity, Claude Code, Cursor, Copilot) e engenheiros de software seniores encarregados de manter, estender ou evoluir o ecossistema do **FileFlow**.

<p align="center">
  <a href="AGENTS.md"><b>🇺🇸 English Version</b></a> |
  <a href="AGENTS_PT-BR.md"><b>🇧🇷 Versão em Português</b></a>
</p>

---

## 🎯 1. Identidade e Propósito do Projeto

- **Nome da Aplicação:** `FileFlow`
- **Identificador de Pacote:** `com.fileflow.app`
- **Versão Atual:** `1.1.0` (versionCode: `2`)
- **Plataformas Alvo:** Android 6.0 (API 23) até Android 15 (API 36/37).
- **Objetivo Principal:** Compartilhamento direto e veloz de arquivos ponto a ponto na rede local entre Celulares Android, Tablets, Android TV, Google TV e TV Boxes.
- **Fundamentos Arquiteturais:** 100% offline, sem servidores em nuvem, sem telemetria, criptografia TLS 1.3/1.2 com fixação (*pinning*) de certificado RSA de 2048 bits, injeção manual de dependências (`AppGraph`), interface dupla (Jetpack Compose Mobile + `androidx.tv.material3` Compose TV) e retomada de transferências por deslocamento de bytes confirmados.

---

## 🏗️ 2. Topologia do Repositório

```text
C:\Projetos\Projetos APKS\FileFlow\
├── app/                                        # Módulo principal da aplicação Android
│   ├── build.gradle.kts                        # Dependências, compilação R8/Proguard, Target SDK 36/37
│   ├── proguard-rules.pro                      # Regras mantendo com.fileflow.**, BouncyCastle, Serialization
│   └── src/main/
│       ├── AndroidManifest.xml                 # Filtro duplo (LAUNCHER e LEANBACK_LAUNCHER), FileProvider
│       ├── kotlin/com/fileflow/app/
│       │   ├── AppGraph.kt                     # Contêiner de injeção manual, escopo da aplicação
│       │   ├── AppLog.kt                       # Registrador de diagnósticos circular em memória
│       │   ├── FileFlowApp.kt                  # Subclasse de Application do Android
│       │   ├── IncomingController.kt           # Ponte entre IncomingServer e a interface gráfica
│       │   ├── LocaleHelper.kt                 # Gerenciamento dinâmico de 9 idiomas sem recriar tela
│       │   ├── MainActivity.kt                 # Ponto de entrada único com ramificação Mobile/TV
│       │   └── ui/
│       │       ├── AppViewModel.kt             # ViewModel principal unificada para Celular e TV
│       │       ├── FileFlowRoot.kt             # Hospedeiro composable raiz
│       │       ├── Format.kt                   # Formatadores de tamanho em bytes, velocidade e tempo
│       │       ├── ShareReceiverActivity.kt    # Alvo do menu de compartilhamento do Android
│       │       ├── common/LanguageDialog.kt    # Caixa de diálogo para troca de idiomas ao vivo
│       │       ├── mobile/                     # Telas para Celular e Tablet (Compose Material 3)
│       │       │   ├── ListScreens.kt          # Listagem de transferências ativas e histórico
│       │       │   ├── MobileApp.kt            # Estrutura de navegação inferior e tela inicial
│       │       │   ├── ReceiveScreen.kt        # Exibição de QR Code e PIN numérico de 6 dígitos
│       │       │   ├── SendScreen.kt           # Lista de aparelhos descobertos e seletor de arquivos
│       │       │   └── SettingsScreen.kt       # Renomeação, tema e gestão de confiáveis
│       │       ├── theme/Theme.kt              # Temas Escuro, Claro e Preto Puro (AMOLED)
│       │       └── tv/TvApp.kt                 # Interface de 10 pés para Android TV / Google TV
│       └── res/                                # Recursos XML, drawables vetoriais, banner e 9 idiomas
│
├── core/                                       # Subprojetos puros (JVM) e de plataforma Android
│   ├── model/                                  # [Módulo JVM] Modelos de domínio e estados
│   │   ├── build.gradle.kts
│   │   └── src/main/kotlin/.../model/
│   │       └── Models.kt                       # DeviceInfo, FileMeta, TransferItem, TransferState
│   │
│   ├── protocol/                               # [Módulo JVM] Protocolo em frames binários e controle JSON
│   │   ├── build.gradle.kts
│   │   ├── src/main/kotlin/.../protocol/
│   │   │   ├── ControlMsg.kt                   # Sealed class: Hello, Offer, Begin, End, Verify...
│   │   │   ├── FrameIO.kt                      # Leitor/escritor de frames [u8 tipo][u32 tam][payload]
│   │   │   ├── Hashing.kt                      # Cálculo em fluxo de SHA-256 e DigestOutputStream
│   │   │   └── Protocol.kt                     # Constantes do protocolo (CHUNK_SIZE = 1MB, MAX_FRAME = 4MB)
│   │   └── src/test/kotlin/.../protocol/
│   │       └── FrameIOTest.kt                  # Testes unitários do empacotamento de frames
│   │
│   ├── pairing/                                # [Módulo JVM] Identidade criptográfica e confiança
│   │   ├── build.gradle.kts
│   │   ├── src/main/kotlin/.../pairing/
│   │   │   ├── DeviceIdentity.kt               # Keystore PKCS#12, par RSA 2048, certificado X.509
│   │   │   ├── Pairing.kt                      # Codec de payload QR (prefixo FF1:), gerador de PIN
│   │   │   └── PinningTrustManager.kt          # TrustManager que valida a impressão digital SHA-256
│   │   └── src/test/kotlin/.../pairing/
│   │       └── PairingTest.kt                  # Testes de criação de chaves e codec do QR Code
│   │
│   ├── transport/                              # [Módulo JVM] Sockets TLS, motor e lógica de retomada
│   │   ├── build.gradle.kts
│   │   ├── src/main/kotlin/.../transport/
│   │   │   ├── IncomingServer.kt               # SSLServerSocket, handshake e loop receptor de chunks
│   │   │   ├── OutgoingTransfer.kt             # SSLSocket cliente, negociação e emissor de chunks
│   │   │   ├── SendSource.kt                   # Abstração de fonte de bytes (File ou ContentResolver)
│   │   │   ├── SessionSecurity.kt              # Construtor de SSLContext para servidor e cliente
│   │   │   ├── Stores.kt                       # Interfaces para TrustedStore e PendingStore
│   │   │   └── TransferEngine.kt               # Orquestrador de filas, métricas de taxa e watchdog
│   │   └── src/test/kotlin/.../transport/
│   │       └── TransferEndToEndTest.kt         # Teste ponta a ponta com TLS real em localhost
│   │
│   ├── discovery/                              # [Módulo Android] Descoberta de aparelhos na rede local
│   │   ├── build.gradle.kts
│   │   └── src/main/kotlin/.../discovery/
│   │       ├── BroadcastDiscovery.kt           # Emissor/receptor UDP (porta 41748) para redes restritas
│   │       ├── DiscoveryDefaults.kt            # Portas padrão TCP 41747, UDP 41748, _fileflow._tcp.
│   │       ├── LinkMonitor.kt                  # Monitor de conectividade e status Wi-Fi do Android
│   │       └── NsdDiscovery.kt                 # Anunciador e buscador mDNS via NsdManager nativo
│   │
│   ├── data/                                   # [Módulo Android] Banco de dados e persistência
│   │   ├── build.gradle.kts
│   │   └── src/main/kotlin/.../data/
│   │       ├── AppDb.kt                        # SQLiteOpenHelper (tabelas: trusted, pending, history)
│   │       ├── SettingsStore.kt                # Jetpack DataStore Preferences (nome, tema, diretório)
│   │       └── Stores.kt                       # Implementações concretas de TrustedStore e PendingStore
│   │
│   └── storage/                                # [Módulo Android] Gerenciamento de armazenamento
│       ├── build.gradle.kts
│       └── src/main/kotlin/.../storage/
│           └── DestinationManager.kt           # SAF Tree URI, MediaStore Downloads, duplicatas, espaço
│
├── gradle/
│   └── libs.versions.toml                      # Catálogo centralizado de versões
├── build.gradle.kts                            # Script de compilação raiz
├── settings.gradle.kts                         # Declaração dos subprojetos
├── gradle.properties                           # Opções de memória JVM e parâmetros AndroidX
├── local.properties.example                    # Modelo de configuração do Android SDK
├── .gitignore                                  # Definições de arquivos ignorados no Git
├── LICENSE                                     # Licença MIT
├── README.md                                   # Documentação geral em inglês
├── README_PT-BR.md                             # Documentação geral em português
├── AGENTS.md                                   # Guia arquitetural em inglês
├── AGENTS_PT-BR.md                             # Guia arquitetural em português (este arquivo)
└── FileFlow-v1.0.1.apk                         # Pacote APK pré-compilado de distribuição
```

---

## ⚡ 3. Diretrizes de Arquitetura para Agentes de IA

### 1. Injeção Manual de Dependências (Zero Frameworks Pesados)
- **Decisão:** NÃO utilize bibliotecas reflexivas ou geradoras de código como Dagger, Hilt ou Koin.
- **Justificativa:** O FileFlow foi projetado para inicialização instantânea em TV Boxes baratas com processadores Cortex-A53 e apenas 1 GB ou 2 GB de memória RAM.
- **Padrão:** Injeção manual via [`AppGraph.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/app/src/main/kotlin/com/fileflow/app/AppGraph.kt). Todas as instâncias essenciais (`engine`, `destination`, `nsd`, `broadcast`, `trustedStore`, `db`) residem no contêiner `AppGraph`, acessado centralmente via `FileFlowApp.graph`.

### 2. Paradigma de Interface Dupla (Celular vs Android TV)
- **Detecção:** A classe [`MainActivity.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/app/src/main/kotlin/com/fileflow/app/MainActivity.kt) invoca `AppGraph.isTvDevice()`, verificando `UI_MODE_TYPE_TELEVISION` e a flag do sistema `FEATURE_LEANBACK`.
- **Modo Celular (`ui/mobile/MobileApp.kt`):** Interface Material 3 por toque com barra de navegação inferior, folhas de ação modais e seletor de fotos nativo do sistema.
- **Modo TV (`ui/tv/TvApp.kt`):** Desenvolvido com `androidx.tv.material3.*`.
  - *Regra do D-Pad:* Qualquer elemento clicável deve receber e transferir foco via controle remoto (Cima/Baixo/Esquerda/Direita/OK/Voltar).
  - *Sem Suposição de Toque:* Nunca dependa de arrastar, pinça para zoom ou gestos ocultos na interface da TV.
  - *Navegador de Mídia na TV:* A TV conta com um explorador próprio que lê o MediaStore do aparelho dividido em Vídeos, Fotos, Músicas e Downloads, permitindo enviar arquivos da TV para o celular sem a necessidade de instalar um gerenciador de arquivos separado.

### 3. Ciclo de Vida sem Consumo Fantasma de Bateria
- **Decisão:** O FileFlow NÃO mantém serviços em segundo plano rodando indefinitivamente quando fechado.
- **Mecânica:** O servidor TLS e os anunciadores mDNS/UDP são iniciados em `onStart()` e desligados em `onStop()` da Activity principal. A escuta da rede ocorre exclusivamente enquanto o aplicativo está ativo na tela.

---

## 🔐 4. Segurança Criptográfica e Pareamento

### 1. Identidade TLS (`DeviceIdentity`)
- Gera um par de chaves **RSA de 2048 bits** e um **certificado X.509 autoassinado** com validade de 10 anos através do BouncyCastle.
- Armazena a chave privada em um keystore PKCS#12 (`identity.p12`) no armazenamento interno e seguro do app.
- Extrai a impressão digital SHA-256:
  $$\text{Fingerprint} = \text{hex}(\text{SHA-256}(\text{Certificate.getEncoded}()))$$

### 2. Confiança na Primeira Conexão (TOFU) e Fixação
- Conexões de entrada e saída são interceptadas por [`PinningTrustManager`](file:///C:/Projetos/Projetos%20APKS/FileFlow/core/pairing/src/main/kotlin/com/fileflow/core/pairing/PinningTrustManager.kt).
- Quando o par já é conhecido, o TrustManager compara o hash do certificado recebido com o gravado no banco de dados; qualquer divergência rejeita a conexão imediatamente com `CertificateException`.
- Na primeira conexão:
  - **Pareamento por QR Code:** O QR Code codifica `FF1:<base64url(JSON)>` contendo o IP, a porta, o token temporário e a impressão digital do certificado. O cliente conecta já fixando o certificado do par.
  - **Pareamento por Código Numérico de 6 Dígitos:** O receptor exibe um código gerado aleatoriamente. O cliente envia `ControlMsg.Hello(pairCode = "...")`. O servidor valida em tempo constante com `MessageDigest.isEqual` para repelir ataques de temporização. Sendo aceito, a impressão digital é registrada em `TrustedDeviceStore`.

---

## 📦 5. Especificação do Protocolo em Frames (v1)

### 1. Cabeçalho Binário Compacto
O transporte ocorre na porta TCP `41747`. Todos os pacotes contam com um cabeçalho estrito de 5 bytes:
```text
 0                   1                   2                   3
 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|  Tipo (1 Byte)|             Tamanho Payload (4 Bytes BE)      |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                     Dados do Payload (N Bytes) ...            |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
```
- **`Tipo 1 (CONTROL)`:** String JSON codificada em UTF-8 representando uma subclasse de `ControlMsg`.
- **`Tipo 2 (CHUNK)`:** Bloco de bytes binários de dados do arquivo em transferência (até $1\text{ MiB} = 1.048.576\text{ bytes}$).

### 2. Mensagens de Controle
1. `Hello(protocolVersion, device, token, pairCode)`
2. `HelloAck(ok, reason, device)`
3. `Offer(transferId, files)`
4. `OfferAck(accept, reason, resumes, skips)`
5. `Begin(fileId, offset)`
6. `End(fileId, sha256)`
7. `Verify(fileId, ok, savedName)`
8. `Progress(fileId, confirmed)`
9. `Pause(transferId)`, `Resume(transferId)`, `Cancel(transferId, reason)`

### 3. Mecânica de Retomada
1. Arquivos recebidos são temporariamente gravados com extensão `.part`.
2. O receptor armazena no SQLite o volume de bytes confirmados periodicamente.
3. Se a conexão cair, ao reconectar, o receptor informa `resumes = mapOf(fileId to bytesConfirmados)` no `OfferAck`.
4. O emissor avança seu fluxo de leitura e envia `Begin(fileId, offset = bytesConfirmados)`.
5. Ao concluir os bytes, o emissor emite `End(sha256 = hashTotalDoArquivo)`.
6. O receptor executa o hash do arquivo inteiro em disco desde o início até o fim. Somente se o hash for estritamente idêntico o arquivo `.part` é renomeado para o nome final.

---

## 🗄️ 6. Compatibilidade de Armazenamento no Android

A classe [`DestinationManager.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/core/storage/src/main/kotlin/com/fileflow/core/storage/DestinationManager.kt) lida com as particularidades das diferentes versões do Android:

1. **Storage Access Framework (SAF Tree URI):** Quando o usuário seleciona uma pasta personalizada, as operações ocorrem diretamente via `DocumentFile`.
2. **Android 10+ (API 29+) MediaStore:** Grava na coleção pública `MediaStore.Downloads` marcando `IS_PENDING = 1` durante o download e liberando com `IS_PENDING = 0` após a verificação.
3. **Android Legado (API $\le$ 28):** Grava na pasta pública de Downloads através de `Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)`.
4. **Reserva do Aplicativo:** `context.getExternalFilesDir(null)/recebidos`.

---

## 🧪 7. Verificação Automatizada e Testes

Os módulos centrais são construídos em Kotlin puro (JVM) e executam de maneira autônoma sem emulador:

```bash
# Executa todos os testes unitários de todos os módulos
./gradlew test

# Executa os testes do módulo de transporte (soquetes TLS reais em 127.0.0.1)
./gradlew :core:transport:test --info
```

### Destaque de Teste
- [`TransferEndToEndTest.kt`](file:///C:/Projetos/Projetos%20APKS/FileFlow/core/transport/src/test/kotlin/com/fileflow/core/transport/TransferEndToEndTest.kt): Inicia um servidor TLS em memória, gera identidades criptográficas, conecta o cliente, transfere arquivos múltiplos, derruba intencionalmente a conexão no meio, reconecta, valida a retomada a partir dos offsets e confirma o hash SHA-256 final.

---

## ⚠️ 8. Armadilhas Conhecidas e Boas Práticas

> [!IMPORTANT]
> **1. Não use serializadores reflexivos**
> Nunca adicione Jackson ou GSON ao projeto. Utilize `kotlinx.serialization` com `@Serializable`.

> [!WARNING]
> **2. Mantenha a estabilidade dos frames**
> Nunca altere nomes de campos existentes ou a ordem do cabeçalho binário sem incrementar a constante `Protocol.VERSION`.

> [!CAUTION]
> **3. Componentes no Android TV**
> Em `ui/tv/TvApp.kt`, utilize exclusivamente componentes do pacote `androidx.tv.material3.*` (`Button`, `Card`, `Text`, `Surface`). Não misture componentes da biblioteca móvel padrão, pois eles desativam o controle de foco pelo D-Pad do controle remoto.

> [!TIP]
> **4. Acesso a estados em Compose**
> Ao inspecionar conjuntos em Compose (`in`), verifique se a variável foi delegada com `by` ou declarada com `val`: se for `val expandedIds = remember { mutableStateOf(setOf<String>()) }`, consulte através de `.value` (ex: `item.transferId in expandedIds.value`).
