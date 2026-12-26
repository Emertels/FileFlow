# ⚡ FileFlow

<p align="center">
  <img src="app/src/main/res/drawable-nodpi/tv_banner.png" alt="Banner do FileFlow" width="480" style="border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.5);" />
</p>

<p align="center">
  <b>Transferência direta de alta velocidade entre Celulares, Tablets, Android TV e Google TV.</b><br>
  <i>100% Rede Local • Sem Necessidade de Internet • Criptografia TLS Ponta a Ponta • Sem Nuvem • Sem Anúncios</i>
</p>

<p align="center">
  <a href="README.md"><b>🇧🇷 Português (Brasil)</b></a> |
  <a href="README_EN.md"><b>🇺🇸 English</b></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Plataforma-Android%206.0%2B%20(API%2023--36)-3DDC84?logo=android&logoColor=white" alt="Plataforma" />
  <img src="https://img.shields.io/badge/Kotlin-2.2.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Interface-Jetpack%20Compose%20%2B%20Compose%20TV-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Seguran%C3%A7a-TLS%20com%20Fixa%C3%A7%C3%A3o%20de%20Certificado-green" alt="Segurança" />
  <img src="https://img.shields.io/badge/Licen%C3%A7a-MIT-blue.svg" alt="Licença" />
</p>

---

## 🌟 Visão Geral

O **FileFlow** é um aplicativo Android moderno e de código aberto para transferência direta de arquivos entre **smartphones, tablets, Android TV, Google TV e TV Boxes** na rede Wi-Fi local, sem necessidade de conexão com a internet ou servidores intermediários.

Inspirado na facilidade de uso do popular *Send Files to TV*, o FileFlow reinventa a experiência com tecnologias modernas:
- **Base Reativa Unificada:** Desenvolvido em Kotlin com Jetpack Compose para celulares e `androidx.tv.material3` para Android TV.
- **Navegação Real por Controle Remoto (D-Pad):** Interface de 10 pés feita sob medida para controles de TV (Cima/Baixo/Esquerda/Direita/OK/Voltar), com cartões de alto contraste, foco visual evidente e QR Code gigante.
- **Velocidade Máxima com Retomada:** Transmissão em blocos binários de 1 MiB com verificação de integridade SHA-256 e retomada automática a partir do último byte confirmado após quedas de sinal.
- **Segurança Local Robusta:** Comunicação criptografada via TLS com certificado RSA 2048 bits autoassinado próprio por aparelho e fixação (*pinning*) de impressão digital.
- **Privacidade Absoluta:** Sem coleta de telemetria, sem analytics, sem contas, sem servidores externos e sem consumo fantasma de bateria em segundo plano.

---

## 🚀 Principais Recursos

| Recurso | Detalhes |
|---|---|
| 📱 **Interface Dupla (Celular e TV)** | Layout por toque no celular e interface dedicada de 10 pés navegável por D-Pad no Android TV. |
| ⚡ **Totalmente Offline** | Atinge a velocidade máxima do Wi-Fi local, transferindo de aparelho para aparelho sem internet. |
| 🔒 **Segurança TLS Ponta a Ponta** | Criptografia TLS 1.3/1.2; pareamento confiável por QR Code ou código numérico de 6 dígitos. |
| 🔄 **Retomada de Transferências** | Retoma arquivos interrompidos a partir do ponto exato (`.part`) com validação completa por hash SHA-256. |
| 📡 **Descoberta Dupla de Rede** | Une Android NSD (mDNS) com varredura por broadcast UDP para funcionar mesmo em roteadores com bloqueio multicast. |
| 📂 **Gerenciamento Inteligente de Armazenamento** | Suporte a Storage Access Framework (SAF), Downloads via MediaStore (Android 10+) e armazenamento legado. |
| 📦 **Instalador de APKs Integrado** | Exibe tamanho, data/hora e permite instalar APKs recebidos diretamente do cartão de transferência. |
| 🗂️ **Filtros por Categoria** | Separa e filtra transferências por categoria (Aplicativos, Vídeos, Imagens, Áudio, Documentos, Outros) no Celular e na TV. |
| 🌐 **9 Idiomas Nativos** | Português (BR - padrão), Inglês, Espanhol, Francês, Alemão, Italiano, Russo, Chinês e Japonês. |
| 🎨 **Temas Visuais** | Tema Escuro (padrão), Tema Claro e Tema Preto Puro (AMOLED). |
| 🛡️ **Zero Consumo em Segundo Plano** | A escuta de rede acompanha estritamente o ciclo de vida da Activity na tela (`onStart`/`onStop`). |

---

## 🏗️ Arquitetura e Módulos

O FileFlow é estruturado como um projeto Gradle modular. O protocolo, a criptografia e o transporte de dados foram isolados em módulos JVM puros, permitindo testes unitários automatizados sem emulador e consumo mínimo de memória em aparelhos de TV modestos:

```
FileFlow/
├── app/                  # Módulo Android App (Telas Compose, Compose TV, AppGraph, ViewModels)
├── core/
│   ├── model/            # [JVM] Modelos de dados (TransferItem, FileMeta, DeviceInfo, Progresso)
│   ├── protocol/         # [JVM] Protocolo binário em frames, mensagens de controle JSON, SHA-256
│   ├── pairing/          # [JVM] Identidade TLS (RSA 2048), gerador de certificado, codec de QR, PinningTrustManager
│   ├── transport/        # [JVM] Servidor/Cliente TLS, filas por destino, streaming de chunks, retomada
│   ├── discovery/        # [Android] Descoberta mDNS (NSD), broadcast UDP alternativo, LinkMonitor de Wi-Fi
│   ├── data/             # [Android] SQLite nativo (Histórico, Confiáveis, Pendências), DataStore
│   └── storage/          # [Android] Provedor SAF, MediaStore, resolução de duplicatas e checagem de espaço
└── gradle/               # Catálogo de versões (libs.versions.toml)
```

### Responsabilidades dos Módulos

| Módulo | Tipo | Responsabilidade |
|---|---|---|
| **`:core:model`** | Kotlin Puro (JVM) | Modelos compartilhados, enumerações de estado (`TransferState`), metadados de arquivos e progresso. |
| **`:core:protocol`** | Kotlin Puro (JVM) | Formato de frame `[u8 tipo][u32 tamanho][payload]`, mensagens de controle (`Hello`, `Offer`, `Begin`, `End`), cálculo SHA-256 em fluxo. |
| **`:core:pairing`** | Kotlin Puro (JVM) | Armazenamento de chaves PKCS#12, geração de certificado autoassinado (BouncyCastle), payload de QR (`FF1:`), verificação de PIN em tempo constante. |
| **`:core:transport`** | Kotlin Puro (JVM) | `TransferEngine`, `IncomingServer`, `OutgoingTransfer`, fila de envio por destino, estatísticas de velocidade e expiração por inatividade. |
| **`:core:discovery`** | Biblioteca Android | Integração com `NsdManager` do Android, emissor/receptor de broadcast UDP (porta 41748), ouvinte de rede Wi-Fi. |
| **`:core:data`** | Biblioteca Android | Banco de dados `AppDb` (`SQLiteOpenHelper`), tabela de dispositivos confiáveis, persistência de transferências pendentes e `SettingsStore` (`DataStore`). |
| **`:core:storage`** | Biblioteca Android | `DestinationManager`, gerenciamento de URIs de pasta via SAF, Downloads do MediaStore, políticas de duplicados (`PERGUNTAR`, `RENOMEAR`, `SOBRESCREVER`, `IGNORAR`). |
| **`:app`** | App Android | Injeção manual de dependências (`AppGraph`), `AppViewModel`, telas do celular em Compose, telas da TV em Compose TV, `ShareReceiverActivity`. |

---

## 📡 Especificação do Protocolo (v1)

A comunicação entre dois aparelhos ocorre sobre uma conexão TCP protegida por TLS (porta padrão `41747`):

```
Emissor (Celular / TV)                            Receptor (TV / Celular)
       |                                                    |
       |--------------- Handshake TLS --------------------->| (Fixação Mútua X.509 / TOFU)
       |                                                    |
       |=== Frame: Hello(protocolVersion, DeviceInfo) =====>|
       |<== Frame: HelloAck(ok, reason, DeviceInfo) ========|
       |                                                    |
       |=== Frame: Offer(transferId, List<FileMeta>) ======>|
       |                                                    | [Receptor exibe prompt ou aceita automático]
       |<== Frame: OfferAck(accept, resumes, skips) ========| (Informa bytes confirmados para retomada)
       |                                                    |
   [Loop para cada arquivo aceito]                          |
       |=== Frame: Begin(fileId, offset) ==================>| [TargetStream abre no offset especificado]
       |=== Frame: Chunk(bloco binário de 1 MiB) ==========>|
       |=== Frame: Chunk(bloco binário de 1 MiB) ==========>|
       |<== Frame: Progress(fileId, confirmedBytes) ========| (Confirmação enviada a cada ~1 MiB)
       |=== Frame: End(fileId, sha256Hex) =================>|
       |<== Frame: Verify(fileId, ok, savedName) ===========| [Receptor valida o hash SHA-256 do arquivo em disco]
       |                                                    |
```

### Formato Binário do Frame
Todo frame que trafega na rede segue um cabeçalho compacto de 5 bytes:
```
+---------------+------------------------+---------------------------------------+
|  Tipo (1 B)   |  Tamanho (4 B, Big-E)  |           Payload (N bytes)           |
+---------------+------------------------+---------------------------------------+
| 0x01: CONTROL | String JSON (UTF-8)    | ControlMsg (Hello, Offer, Verify, etc)|
| 0x02: CHUNK   | Bytes binários puros   | Até 1 MiB do arquivo em trânsito      |
+---------------+------------------------+---------------------------------------+
```

---

## 🔒 Segurança e Privacidade

- **Identidade Criptográfica Própria:** Na primeira execução, o aplicativo gera automaticamente um par de chaves RSA de 2048 bits e um certificado X.509 autoassinado com validade de 10 anos, armazenado em um keystore PKCS#12 na memória privada.
- **Fixação de Certificado (Pinning) e TOFU:**
  - **Pareamento por QR Code:** O QR Code contém o IP, a porta, o token temporário e a impressão digital SHA-256 do certificado do receptor. O emissor fixa o certificado antes de enviar os arquivos.
  - **Pareamento por Código Numérico:** Código de 6 dígitos gerado com `SecureRandom` e comparado em tempo constante (`MessageDigest.isEqual`) para neutralizar ataques de temporização (*timing attacks*).
  - **Gestão de Confiáveis:** Dispositivos aprovados podem ser favoritados, renomeados ou revogados a qualquer momento nas Configurações.
- **Isolamento de Dados:** Nenhum dado é enviado para a internet. O aplicativo não utiliza analytics, anúncios ou bibliotecas de rastreamento.

---

## 📲 Download (Releases)

O APK oficial compilado está disponível na aba **[Releases](https://github.com/Emertels/FileFlow/releases)** do repositório.

---

## 🗺️ Roadmap de Evolução

- [x] Transferência direta e rápida na rede local
- [x] Interface dupla Compose (Celular) e Compose TV (Android TV)
- [x] Descoberta dupla via mDNS (NSD) e broadcast UDP
- [x] Criptografia TLS com fixação de certificado e pareamento por QR/PIN
- [x] Pausa, retomada e validação de integridade por SHA-256
- [x] Internacionalização com 9 idiomas trocáveis na hora
- [ ] Transferência de pastas completas preservando a estrutura de subdiretórios
- [ ] Interface web local (envio de arquivos do navegador do PC/Mac para a TV via HTTP)
- [ ] Multiplexação de streams paralelos para conexões Wi-Fi 6/7 ultra-rápidas

---

## 👨‍💻 Sobre o Autor & Redes Oficiais

Desenvolvido e mantido por **Emerson Teles** (conhecido na comunidade como **Emertels**).

Entusiasta de tecnologia, informática, eletrônica, jogos, manutenção avançada de sistemas e tradução/localização técnica de softwares para Português do Brasil (PT-BR). Desenvolvedor focado em utilitários práticos, ferramentas de produtividade, automação inteligente e correções de sistema para a comunidade.

### 🌐 Conecte-se comigo & Comunidades Oficiais

<div align="left">

[![GitHub](https://img.shields.io/badge/GitHub-Emertels-181717?style=for-the-badge&logo=github&logoColor=white)](https://github.com/emertels)
[![Website](https://img.shields.io/badge/Website-Emerson_Teles-0070F3?style=for-the-badge&logo=googlechrome&logoColor=white)](https://emertels.github.io)
[![Discord](https://img.shields.io/badge/Discord-Emertels%20Server-5865F2?style=for-the-badge&logo=discord&logoColor=white)](https://emertels.github.io/discord)
[![X / Twitter](https://img.shields.io/badge/X_Twitter-@emertels-000000?style=for-the-badge&logo=x&logoColor=white)](https://x.com/emertels)
[![YouTube](https://img.shields.io/badge/YouTube-Emerson_Teles-FF0000?style=for-the-badge&logo=youtube&logoColor=white)](https://www.youtube.com/@emersonteles2379)
[![Telegram](https://img.shields.io/badge/Telegram-Aplicativos%20Mods-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/apksmodsandroid)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-Apoiar%20Projeto-FF5E5B?style=for-the-badge&logo=kofi&logoColor=white)](https://ko-fi.com/emertels)

</div>
