# CamX — vistoria fotográfica com registo de hora e local

[![Android CI](https://github.com/Fabio-Costa11/CamX/actions/workflows/android.yml/badge.svg?branch=master)](https://github.com/Fabio-Costa11/CamX/actions/workflows/android.yml)

CamX é uma app Android para registar vistorias com fotografias, por exemplo o estado de um veículo na entrega e na devolução. Cada foto leva uma marca de água com a matrícula, as coordenadas GPS e a data e a hora (obtidas por NTP sempre que há rede), e fica identificada pelo SHA-256 do ficheiro final. No fim, a vistoria é partilhada como relatório: as imagens e um texto com os dados e o hash de cada prova.

O objetivo é dar a cada foto um registo de **quando** e **onde** foi tirada e permitir detetar alterações posteriores ao ficheiro. Não é uma certificação: a hora e o local podem ser falsificados, como explicam as [limitações](#limitações).

📥 **[Descarregar o APK](https://github.com/Fabio-Costa11/CamX/releases/latest)** (Android 8.0 ou superior, com câmara e GPS)

> 🇬🇧 **In English:** CamX is an Android app for photo inspections, such as recording a vehicle's condition at handover and return. Each photo is stamped with the licence plate, GPS coordinates and date and time (from NTP when online), and is identified by the SHA-256 hash of the final file. The inspection is shared as a report with the images and each proof's data and hash. Built with Kotlin, Jetpack Compose, CameraX, Fused Location and DataStore, using MVVM. It has 61 automated tests (42 JVM and 19 Compose UI tests) and was tested by hand on a Samsung Galaxy A35. The interface is in Portuguese. A demo APK is available under [Releases](https://github.com/Fabio-Costa11/CamX/releases/latest).

## Capturas

| Início | Câmara | Revisão | Foto final |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/inicio.png" width="200" alt="Ecrã inicial com a vistoria guardada AA-00-AA, três provas, o botão Continuar vistoria e a opção de iniciar outra"> | <img src="docs/screenshots/camera.png" width="200" alt="Pré-visualização da câmara com matrícula, estado do GPS, flash, troca de câmara, captura e revisão"> | <img src="docs/screenshots/revisao.png" width="200" alt="Ecrã de revisão com três provas em grelha"> | <img src="docs/screenshots/foto-final.png" width="200" alt="Foto final com a marca de água"> |

As capturas usam a matrícula de teste `AA-00-AA`. A do ecrã inicial é de um emulador Pixel 8 (Android 15); as outras são de um Samsung Galaxy A35. A barra de estado foi cortada. Na foto final, as coordenadas GPS foram tapadas com uma barra preta por privacidade, e a imagem foi reduzida para 1080×1440. A hora, a matrícula e a fonte do tempo estão como a app os gera.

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
- **Hora de rede (NTP):** a hora vem de `time.google.com` por NTP, com 2 tentativas de 3 s e um limite de 6 s para toda a espera, DNS incluído. Se ambas falharem, a app usa o relógio do sistema. A fonte fica escrita na foto: `🔵 NTP` ou `🟠 Sistema`.
- **Marca de água:** cada foto leva a matrícula, o GPS, a data/hora com fuso horário e a fonte do tempo. O texto é proporcional à resolução e a orientação da foto é corrigida.
- **Hash SHA-256 do ficheiro:** é calculado sobre o JPEG final, já com a marca de água, e guardado com a prova. Qualquer pessoa pode confirmá-lo sobre a imagem recebida:
  ```bash
  sha256sum forensic_proof_1796136267154.jpg                          # Linux/macOS
  Get-FileHash forensic_proof_1796136267154.jpg -Algorithm SHA256     # Windows PowerShell
  ```
- **Revisão:** até 10 provas por vistoria, em grelha. Eliminar uma prova pede confirmação.
- **Relatório:** a partilha abre o seletor do sistema e envia as imagens e um texto com, para cada prova, o nome do ficheiro, o SHA-256, a data/hora, o GPS e a fonte do tempo.
  - Enviar não termina a vistoria. Cancelar a partilha, ou a app de destino falhar, não perde nada, e o relatório pode ser reenviado.
  - Quando se escolhe a app de destino, a revisão mostra "Relatório partilhado às HH:mm". Juntar ou eliminar provas apaga esta indicação.
  - A vistoria termina com **Terminar**, que pede confirmação e avisa se as provas atuais ainda não foram partilhadas.
  - São enviadas cópias, em `cache/partilha`, que ficam 24 h para a app de destino as poder ler.
  - Sem provas, o botão de envio fica desativado.
- **Sessão persistente:** a vistoria em curso é guardada em DataStore. Ao reabrir a app, ou ao voltar da câmara, o ecrã inicial oferece continuá-la.
  - As provas ficam em `files/provas`, uma pasta privada da app que o sistema não limpa.
  - Ao arrancar, a app muda para lá as provas gravadas por versões anteriores à primeira Release, que ficavam na cache.
  - Se o ficheiro de uma prova tiver desaparecido, o ecrã inicial avisa quantas se perderam.
  - As fotos de capturas interrompidas e as cópias enviadas há mais de 24 h são apagadas.
  - As provas e a sessão ficam fora da cópia de segurança na nuvem.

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
HomeScreen ─┐                      CameraViewModel                  InspectionRepository (provas + sessão)
CameraScreen├─ collectAsState ───▶  StateFlow<CameraUiState>  ───▶    └ SessionManager (DataStore + JSON)
ReviewScreen┘  ◀── eventos ──────  (captura, GPS, hash,             TimeManager (NTP / sistema)
                                    marca de água, partilha)        FusedLocationProviderClient
                                                                    CameraX ImageCapture
```

- `CameraViewModel` (`AndroidViewModel`) guarda o estado num `MutableStateFlow<CameraUiState>` e expõe-o só para leitura. Os ecrãs observam-no com `collectAsStateWithLifecycle()`.
- A captura é feita numa coroutine. Primeiro obtém a hora (`timeManager.getCertifiedTime()`) e a localização. Depois tira a foto, desenha a marca de água, calcula o SHA-256 do ficheiro final e entrega a prova ao `InspectionRepository`.
- O `InspectionRepository` é dono da vistoria: grava a sessão a cada alteração, guarda os ficheiros das provas e prepara as cópias para partilha. As operações correm uma de cada vez, pela ordem em que são pedidas. Uma prova cuja captura termina depois de a vistoria mudar de matrícula é descartada.
- A lógica sem dependências do Android está em ficheiros próprios, para poder ser testada na JVM. O cliente NTP entra no `TimeManager` através da interface `NtpClient`, por isso os testes podem usar um cliente falso.
- Ficheiros principais, em `app/src/main/java/com/fjvc/camx/`:
  - `MainActivity.kt`: navegação e ecrãs Compose;
  - `CameraViewModel.kt`: estado, captura, desenho da marca de água e partilha;
  - `InspectionRepository.kt`: vistoria em curso, ficheiros das provas, migração, limpeza e cópias para partilha;
  - `SessionManager.kt`: modelo da prova e da sessão, persistência e serialização em JSON;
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
git clone https://github.com/Fabio-Costa11/CamX.git
cd CamX
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # testes JVM, sem telemóvel
./gradlew connectedDebugAndroidTest   # testes de UI, com telemóvel ou emulador ligado
```

Também se pode abrir a pasta no Android Studio e usar **Run**. Ao entrar na câmara pela primeira vez, a app pede acesso à câmara e à localização.

## Estado dos testes

### Testes automáticos

42 testes JVM, em `app/src/test/`, e 19 testes de UI em Compose, em `app/src/androidTest/`. Em cada push e pull request para `master`, o GitHub Actions corre os testes JVM com o JDK 17 e compila os testes de UI (`.github/workflows/android.yml`). Os testes de UI precisam de um aparelho e correm-se à mão com `connectedDebugAndroidTest`. Os 19 passaram num emulador Pixel 8 (Android 15) e no Galaxy A35 (Android 17). No fim, o `connectedDebugAndroidTest` desinstala a app e apaga os seus dados. Num telemóvel com uma vistoria guardada, instala-se a app e o APK de teste com `adb install -r` e corre-se `adb shell am instrument -w com.fjvc.camx.test/androidx.test.runner.AndroidJUnitRunner`.

**Testes JVM**

| Classe | Testes | O que verifica |
|---|:---:|---|
| `TimeManagerTest` | 7 | NTP à primeira tentativa; falha seguida de sucesso; duas falhas (timeout, DNS, outra exceção), que caem para `🟠 Sistema`; um pedido bloqueado, cortado no limite total |
| `FileHashingTest` | 3 | SHA-256 com os vetores do NIST: ficheiro vazio, "abc" e um milhão de "a" (lido em vários blocos) |
| `WatermarkTextTest` | 4 | Texto da marca de água com e sem GPS; data no fuso pedido; coordenadas negativas |
| `SessionSerializationTest` | 7 | Sessão em JSON, ida e volta, com e sem a hora da partilha; sessão gravada por uma versão antiga; campos desconhecidos ignorados; JSON vazio, em falta ou corrompido |
| `InspectionRepositoryTest` | 15 | Provas fora da cache; partilha cancelada, cache limpa e processo reiniciado sem perder provas; migração das provas antigas que estavam na cache; provas sem ficheiro contadas; limpeza de órfãs e de cópias antigas; cópias de partilha; nova vistoria, eliminar e terminar apagam os ficheiros certos; prova de outra matrícula descartada |
| `InspectionStartTest` | 6 | Decisão do ecrã inicial: continuar, começar ou pedir confirmação; comparação de matrículas |

**Testes de UI**

| Classe | Testes | O que verifica |
|---|:---:|---|
| `HomeScreenTest` | 13 | Ecrã inicial: cartão da vistoria guardada e "Continuar"; aviso de provas perdidas; botão inativo até a sessão ser lida; matrícula nova em maiúsculas; a tecla de ação do teclado faz o mesmo que o botão; a mesma matrícula escrita de outra forma continua a vistoria; outra matrícula com provas pede confirmação (cancelar mantém, confirmar começa); sem provas começa logo; descartar pede confirmação, com e sem provas |
| `ReviewScreenTest` | 6 | Revisão: envio desativado sem provas; enviar não termina a vistoria; hora da partilha; terminar pede confirmação e avisa se as provas não foram partilhadas; eliminar pede confirmação (cancelar mantém, confirmar elimina a prova certa) |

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

A gestão das provas (versão com as provas em `files/provas`) foi verificada num emulador Pixel 8 (Android 15) e no Galaxy A35 (Android 17). Foram verificados:
- a atualização a partir da versão anterior, com fotos reais a mudar da cache para `files/provas` com o mesmo hash;
- uma foto nova, guardada em `files/provas`;
- a partilha cancelada, que mantém a vistoria, e o reenvio do relatório;
- a escolha de uma app de destino, que regista a hora da partilha;
- a cache limpa seguida do fecho forçado da app, e a app terminada pelo sistema em segundo plano. Nos dois casos, a vistoria volta ao reabrir.
  - No emulador, a cache foi limpa pelo sistema (`pm trim-caches`).
  - No A35, foi limpa só a cache da app.
- a limpeza de fotos órfãs e de cópias antigas;
- eliminar e terminar, ambos com confirmação, e o aviso de terminar antes e depois de partilhar;
- o envio desativado sem provas;
- o aviso de prova perdida.

O logcat do A35 não mostrou falhas nem ANR.

Duas coisas não foram verificadas no telemóvel:
- A exclusão da cópia de segurança na nuvem. As regras estão no APK, mas testá-la obrigava a enviar uma cópia para a nuvem.
- A captura que termina depois de a matrícula mudar. É difícil de provocar à mão e está coberta pelos testes JVM.

## Limitações

- **O hash prova a integridade do ficheiro, mas não é uma assinatura legal.** Mostra que a imagem não mudou desde que a app a gerou. Não usa chave, certificado nem carimbo temporal de uma entidade de confiança, por isso quem alterar a foto pode calcular um hash novo e trocá-lo no relatório. Só serve de prova se o relatório original ficar guardado noutro lado, por exemplo se for enviado logo a outra pessoa.
- **A hora e o local podem ser falsificados, mesmo sem alterar a app.**
  - Quando as duas tentativas NTP falham, ou passam 6 s, vale a hora do sistema. Basta estar sem rede e mudar o relógio do telemóvel. A fonte `🟠 Sistema` fica indicada na foto.
  - A app não deteta localizações simuladas nem as assinala na foto.
  - O NTP não é autenticado.
  - Num teste no emulador, com o relógio em 2020, sem rede e com a localização simulada, a app gerou uma foto com data e local falsos e um hash correto.
- **A hora gravada é anterior à foto.** A app obtém primeiro a hora, depois a localização, e só então fotografa. Em seis capturas medidas no emulador, a diferença foi de 3,8 a 14,2 s. Não foi medida num telemóvel.
- **"Relatório partilhado" quer dizer que foi escolhida uma app de destino, não que o relatório chegou.** O Android não informa a app sobre o envio: a hora aparece mesmo que a app de destino seja fechada sem enviar. Por isso, o aviso de Terminar pede para confirmar primeiro que o relatório chegou.
- **As provas ficam só no telemóvel**, na pasta privada da app. Não são copiadas para a galeria nem para a cópia de segurança na nuvem. Limpar os dados da app ou desinstalá-la apaga a vistoria em curso.
- **A interface só está em português.** Os textos estão em `strings.xml`, prontos para tradução. O texto da marca de água e as fontes do tempo (`🔵 NTP`, `🟠 Sistema`) ficam fixos no código, porque fazem parte do formato da prova.
