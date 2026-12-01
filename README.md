# CamX — vistoria fotográfica com prova de hora e local

CamX é uma app Android para registar vistorias com fotografias, por exemplo o estado de um veículo na entrega e na devolução. Cada foto leva uma marca de água com a matrícula, as coordenadas GPS, a data e a hora (obtidas por NTP sempre que há rede) e um hash SHA-256. No fim, a vistoria é partilhada como relatório: as imagens e um texto com os dados de cada prova.

O objetivo é dar a cada foto um registo de **quando** e **onde** foi tirada, difícil de contestar sem ser preciso confiar no relógio do telemóvel.

## Capturas

| Câmara | Revisão | Foto final |
|:---:|:---:|:---:|
| <img src="docs/screenshots/camera.png" width="250" alt="Pré-visualização da câmara com matrícula, estado do GPS, flash, troca de câmara, captura e revisão"> | <img src="docs/screenshots/revisao.png" width="250" alt="Ecrã de revisão com três provas em grelha"> | <img src="docs/screenshots/foto-final.png" width="250" alt="Foto final com a marca de água"> |

As capturas foram tiradas num Samsung Galaxy A35 com a matrícula de teste `AA-00-AA`. A barra de estado foi cortada. Na foto final, as coordenadas GPS foram tapadas com uma barra preta por privacidade. A hora, a matrícula, a fonte do tempo e o início do hash estão como a app os gera.

## Funcionalidades

- **Vistoria por matrícula:** a matrícula é introduzida no ecrã inicial e fica associada a todas as provas da vistoria.
- **Câmara (CameraX):**
  - pré-visualização em ecrã inteiro;
  - foco por toque, com indicador no ponto tocado;
  - zoom por pinça;
  - flash em três modos (desligado, ligado, lanterna);
  - troca entre câmara traseira e frontal.
- **Permissões:** a app pede acesso à câmara e à localização ao entrar na câmara.
- **GPS:** cada captura pede uma localização de alta precisão ao Fused Location Provider. O estado aparece na barra superior: a aguardar, 🟡 a procurar, 🟢 coordenadas.
- **Hora certificada:** a hora vem de `time.google.com` por NTP, com 3 s de limite. Sem rede, a app usa o relógio do sistema. A fonte fica escrita na foto: `🔵 NTP` ou `🟠 Sistema`.
- **Marca de água:** cada foto leva o início do hash, a matrícula, o GPS, a data/hora com fuso horário e a fonte do tempo. O texto é proporcional à resolução e a orientação da foto é corrigida.
- **Hash SHA-256:** é calculado sobre os bytes da imagem, as coordenadas, o instante e a fonte do tempo.
- **Revisão:** até 10 provas por vistoria, em grelha, com eliminação individual.
- **Relatório:** a partilha envia as imagens e um texto com, para cada prova, o hash completo, a data/hora, o GPS e a fonte do tempo.
- **Sessão persistente:** a vistoria em curso é guardada em DataStore. Fechar e reabrir a app mantém as provas.

## Tecnologias

- **Kotlin** e **Jetpack Compose** (Material 3)
- **CameraX** 1.6 (core, camera2, lifecycle, view)
- **Google Play Services Location** (Fused Location Provider)
- **Jetpack DataStore** (Preferences), para guardar a sessão
- **kotlinx.serialization**, para serializar a sessão em JSON
- **Navigation Compose**, com três ecrãs: início, câmara e revisão
- **Apache Commons Net**, para o cliente NTP
- **Coil**, para as miniaturas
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
- A captura é feita numa coroutine. Primeiro obtém a hora (`TimeManager.getCertifiedTime()`) e a localização. Depois tira a foto, desenha a marca de água, calcula o hash e acrescenta a prova ao estado. Cada alteração grava a sessão.
- Ficheiros principais, em `app/src/main/java/com/fjvc/camx/`:
  - `MainActivity.kt`: navegação e ecrãs Compose;
  - `CameraViewModel.kt`: estado, captura, marca de água, hash e partilha;
  - `SessionManager.kt`: persistência da sessão;
  - `TimeManager.kt`: hora NTP com recurso ao sistema.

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
```

Também se pode abrir a pasta no Android Studio e usar **Run**. Ao entrar na câmara pela primeira vez, a app pede acesso à câmara e à localização.

## Estado dos testes

Não há testes automáticos: `ExampleUnitTest` e `ExampleInstrumentedTest` são os exemplos gerados pelo modelo do projeto. A app foi testada manualmente num Samsung Galaxy A35 com Android 17. Foram verificados:
- as permissões;
- a pré-visualização, o foco por toque, o zoom e os três modos de flash;
- o GPS;
- a hora por NTP com rede e pelo sistema em modo de avião;
- a marca de água;
- a revisão e a eliminação;
- a persistência da sessão.

O logcat não mostrou falhas nem ANR.

## Limitações

- **O hash não permite, nesta versão, verificar o ficheiro partilhado.** É calculado sobre a imagem *antes* de lhe ser desenhada a linha do próprio hash, e inclui também o GPS, o instante e a fonte do tempo. Por isso não coincide com o SHA-256 do JPEG final.
- **O hash não é uma assinatura legal.** Mesmo depois de corrigido, provaria a integridade do ficheiro, mas não usa chave, certificado nem carimbo temporal de uma entidade de confiança. Quem alterar a foto pode recalcular o hash.
- **A hora e o local podem ser falsificados num telemóvel comprometido.**
  - O NTP não é autenticado.
  - Sem rede, vale a hora do sistema. A fonte fica indicada na foto.
  - A app não deteta localizações simuladas.
- **As fotos ficam na cache da app**, que o sistema pode limpar quando falta espaço. Não são copiadas para a galeria.
- **A partilha apaga as fotos cedo demais.** O botão "Enviar relatório" limpa a sessão logo depois de abrir a partilha, e as fotos são apagadas antes de a app de destino as ler. Também não usa `Intent.createChooser`, e o texto segue como `String` em vez da lista que `ACTION_SEND_MULTIPLE` espera.
- **Ao reabrir, a sessão não aparece logo.** A app volta ao ecrã inicial e as provas só reaparecem depois de introduzir de novo a matrícula. Se a matrícula for outra, as provas ficam associadas a ela.
- **Os textos estão no código.** A interface está só em português, sem `strings.xml`.
