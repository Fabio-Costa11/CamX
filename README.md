# CamX — vistoria fotográfica com prova de hora e local

[![Android CI](https://github.com/Fabio-Costa11/CamX/actions/workflows/android.yml/badge.svg?branch=master)](https://github.com/Fabio-Costa11/CamX/actions/workflows/android.yml)

CamX é uma app Android para registar vistorias com fotografias, por exemplo o estado de um veículo na entrega e na devolução. Cada foto leva uma marca de água com a matrícula, as coordenadas GPS e a data e a hora (obtidas por NTP sempre que há rede), e fica identificada pelo SHA-256 do ficheiro final. No fim, a vistoria é partilhada como relatório: as imagens e um texto com os dados e o hash de cada prova.

O objetivo é dar a cada foto um registo de **quando** e **onde** foi tirada, difícil de contestar sem ser preciso confiar no relógio do telemóvel.

## Capturas

| Início | Câmara | Revisão | Foto final |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/inicio.png" width="200" alt="Ecrã inicial com a vistoria guardada AA-00-AA, três provas, o botão Continuar vistoria e a opção de iniciar outra"> | <img src="docs/screenshots/camera.png" width="200" alt="Pré-visualização da câmara com matrícula, estado do GPS, flash, troca de câmara, captura e revisão"> | <img src="docs/screenshots/revisao.png" width="200" alt="Ecrã de revisão com três provas em grelha"> | <img src="docs/screenshots/foto-final.png" width="200" alt="Foto final com a marca de água"> |

As capturas foram tiradas num Samsung Galaxy A35 com a matrícula de teste `AA-00-AA`. A barra de estado foi cortada. Na foto final, as coordenadas GPS foram tapadas com uma barra preta por privacidade, e a imagem foi reduzida para 1080×1440. A hora, a matrícula e a fonte do tempo estão como a app os gera.

## Funcionalidades

- **Vistoria por matrícula:** a matrícula é introduzida no ecrã inicial e fica associada a todas as provas da vistoria.
  - Se houver uma vistoria guardada, o ecrã inicial mostra-a ("Continuar vistoria AA-00-AA", com o número de provas) e permite descartá-la, com confirmação.
  - Uma matrícula diferente da guardada só começa depois de confirmar que as provas anteriores são apagadas. As provas nunca passam para outra matrícula, porque a matrícula está gravada em cada foto.
  - A tecla de ação do teclado ("Ir") também inicia a vistoria: com o cartão à vista, o teclado tapa o botão.
- **Câmara (CameraX):**
  - pré-visualização em ecrã inteiro;
  - foco por toque, com indicador no ponto tocado;
  - zoom por pinça;
  - flash em três modos (desligado, ligado, lanterna);
  - troca entre câmara traseira e frontal.
- **Permissões:** a app pede acesso à câmara e à localização ao entrar na câmara.
- **GPS:** cada captura pede uma localização de alta precisão ao Fused Location Provider. O estado aparece na barra superior: a aguardar, 🟡 a procurar, 🟢 coordenadas.
- **Hora certificada:** a hora vem de `time.google.com` por NTP, com 2 tentativas de 3 s e um limite de 6 s para toda a espera, DNS incluído. Se ambas falharem, a app usa o relógio do sistema. A fonte fica escrita na foto: `🔵 NTP` ou `🟠 Sistema`.
- **Marca de água:** cada foto leva a matrícula, o GPS, a data/hora com fuso horário e a fonte do tempo. O texto é proporcional à resolução e a orientação da foto é corrigida.
- **Hash SHA-256 do ficheiro:** é calculado sobre o JPEG final, já com a marca de água, e guardado com a prova. Qualquer pessoa pode confirmá-lo sobre a imagem recebida:
  ```bash
  sha256sum forensic_proof_1796136267154.jpg                          # Linux/macOS
  Get-FileHash forensic_proof_1796136267154.jpg -Algorithm SHA256     # Windows PowerShell
  ```
- **Revisão:** até 10 provas por vistoria, em grelha, com eliminação individual.
- **Relatório:** a partilha abre o seletor do sistema e envia as imagens e um texto com, para cada prova, o nome do ficheiro, o SHA-256, a data/hora, o GPS e a fonte do tempo. Ao enviar, a vistoria termina e a app volta ao início. As imagens passam para `cache/partilha`, onde a app de destino as pode ler, e essa pasta é esvaziada na partilha seguinte.
- **Sessão persistente:** a vistoria em curso é guardada em DataStore. Ao reabrir a app, ou ao voltar da câmara, o ecrã inicial oferece continuá-la.

## Tecnologias

- **Kotlin** e **Jetpack Compose** (Material 3)
- **CameraX** 1.6 (core, camera2, lifecycle, view)
- **Google Play Services Location** (Fused Location Provider)
- **Jetpack DataStore** (Preferences), para guardar a sessão
- **kotlinx.serialization**, para serializar a sessão em JSON
- **Navigation Compose**, com três ecrãs: início, câmara e revisão
- **Apache Commons Net**, para o cliente NTP
- **Coil**, para as miniaturas
- **JUnit 4** e **Compose UI Test**, para os testes, e **GitHub Actions**, para os correr em cada push e pull request
- Build: Gradle 9.7.1, Android Gradle Plugin 9.4.0, `compileSdk`/`targetSdk` 36, `minSdk` 26

## Arquitetura

MVVM com um único `ViewModel` partilhado pelos ecrãs:

```
UI (Compose)                       ViewModel                        Dados / serviços
───────────────────────            ────────────────────────         ──────────────────────────────
HomeScreen ─┐                      CameraViewModel                  SessionManager (DataStore + JSON)
CameraScreen├─ collectAsState ───▶  StateFlow<CameraUiState>  ───▶  TimeManager (NTP / sistema)
ReviewScreen┘  ◀── eventos ──────  (captura, GPS, hash,             FusedLocationProviderClient
                                    marca de água, partilha)        CameraX ImageCapture
```

- `CameraViewModel` (`AndroidViewModel`) guarda o estado num `MutableStateFlow<CameraUiState>` e expõe-o só para leitura. Os ecrãs observam-no com `collectAsStateWithLifecycle()`.
- A captura é feita numa coroutine. Primeiro obtém a hora (`timeManager.getCertifiedTime()`) e a localização. Depois tira a foto, desenha a marca de água, calcula o SHA-256 do ficheiro final e acrescenta a prova ao estado. Cada alteração grava a sessão.
- A lógica sem dependências do Android está em ficheiros próprios, para poder ser testada na JVM. O cliente NTP entra no `TimeManager` através da interface `NtpClient`, por isso os testes podem usar um cliente falso.
- Ficheiros principais, em `app/src/main/java/com/fjvc/camx/`:
  - `MainActivity.kt`: navegação e ecrãs Compose;
  - `CameraViewModel.kt`: estado, captura, desenho da marca de água e partilha;
  - `SessionManager.kt`: persistência da sessão e a sua serialização em JSON;
  - `TimeManager.kt`: hora NTP com nova tentativa e recurso ao sistema;
  - `WatermarkText.kt`: texto da marca de água e formato da data/hora;
  - `FileHashing.kt`: SHA-256 de um ficheiro;
  - `InspectionStart.kt`: decisão do ecrã inicial (continuar, começar ou pedir confirmação).
- Os textos da interface estão em `app/src/main/res/values/strings.xml`.

## Como correr

Requisitos:
- Android Studio com suporte para o Android Gradle Plugin 9.4.
- JDK 17 ou superior. O projeto foi compilado com o JDK 20 e com o JBR 25 do Android Studio.
- Um telemóvel com Android 8.0 (API 26) ou superior, câmara e GPS. No emulador, a câmara e o GPS são simulados.

```bash
git clone <url-do-repositório>
cd CamX
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # testes JVM, sem telemóvel
./gradlew connectedDebugAndroidTest   # testes de UI, com telemóvel ou emulador ligado
```

Também se pode abrir a pasta no Android Studio e usar **Run**. Ao entrar na câmara pela primeira vez, a app pede acesso à câmara e à localização.

## Estado dos testes

### Testes automáticos

24 testes JVM, em `app/src/test/`, e 11 testes de UI em Compose, em `app/src/androidTest/`. Em cada push e pull request para `master`, o GitHub Actions corre os testes JVM com o JDK 17 e compila os testes de UI (`.github/workflows/android.yml`). Os testes de UI precisam de um aparelho e correm-se à mão com `connectedDebugAndroidTest`; passaram no Galaxy A35 (Android 17) e num emulador Pixel 8 (Android 15).

**Testes JVM**

| Classe | Testes | O que verifica |
|---|:---:|---|
| `TimeManagerTest` | 7 | NTP à primeira tentativa; falha seguida de sucesso; duas falhas (timeout, DNS, outra exceção), que caem para `🟠 Sistema`; um pedido bloqueado, cortado no limite total |
| `FileHashingTest` | 3 | SHA-256 com os vetores do NIST: ficheiro vazio, "abc" e um milhão de "a" (lido em vários blocos) |
| `WatermarkTextTest` | 4 | Texto da marca de água com e sem GPS; data no fuso pedido; coordenadas negativas |
| `SessionSerializationTest` | 4 | Sessão em JSON, ida e volta; JSON vazio, em falta ou corrompido |
| `InspectionStartTest` | 6 | Decisão do ecrã inicial: continuar, começar ou pedir confirmação; comparação de matrículas |

**Testes de UI**

| Classe | Testes | O que verifica |
|---|:---:|---|
| `HomeScreenTest` | 11 | Ecrã inicial: cartão da vistoria guardada e "Continuar"; botão inativo até a sessão ser lida; matrícula nova em maiúsculas; a tecla de ação do teclado faz o mesmo que o botão; a mesma matrícula escrita de outra forma continua a vistoria; outra matrícula com provas pede confirmação (cancelar mantém, confirmar começa); sem provas começa logo; descartar pede confirmação, com e sem provas |

A câmara, o GPS e a partilha dependem do aparelho e foram verificados à mão (ver abaixo).

### Testes manuais

A app foi testada num Samsung Galaxy A35 com Android 17. Foram verificados:
- as permissões;
- a pré-visualização, o foco por toque, o zoom e os três modos de flash;
- o GPS;
- a hora por NTP com rede e pelo sistema em modo de avião;
- a marca de água;
- o hash: o valor guardado pela app coincide com o SHA-256 calculado no PC sobre o ficheiro;
- a revisão e a eliminação;
- a partilha, com um envio real em que as imagens e o texto chegaram ao destino;
- a sessão: reabrir a app depois de a forçar a fechar, continuar e descartar a vistoria, e a pergunta quando se escreve outra matrícula.

O logcat não mostrou falhas nem ANR.

## Limitações

- **O hash prova a integridade do ficheiro, mas não é uma assinatura legal.** Mostra que a imagem não mudou desde que a app a gerou. Não usa chave, certificado nem carimbo temporal de uma entidade de confiança, por isso quem alterar a foto pode calcular um hash novo e trocá-lo no relatório. Só serve de prova se o relatório original ficar guardado noutro lado, por exemplo se for enviado logo a outra pessoa.
- **A hora e o local podem ser falsificados num telemóvel comprometido.**
  - O NTP não é autenticado.
  - Quando as duas tentativas NTP falham, ou passam 6 s, vale a hora do sistema. A fonte fica indicada na foto.
  - A app não deteta localizações simuladas.
- **As fotos ficam na cache da app**, que o sistema pode limpar quando falta espaço. Não são copiadas para a galeria.
- **A interface só está em português.** Os textos estão em `strings.xml`, prontos para tradução. O texto da marca de água e as fontes do tempo (`🔵 NTP`, `🟠 Sistema`) ficam fixos no código, porque fazem parte do formato da prova.
