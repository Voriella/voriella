<p align="center">
  <img src="dok/gambar/voriella.gif" width="192" alt="Voriella, a pixel-art girl with purple hair, waving">
</p>

<h1 align="center">Voriella</h1>

<p align="center">
  An AI assistant for Android with a small Linux computer of its own. No root needed.
</p>

<p align="center">
  English | <a href="README.id.md">Bahasa Indonesia</a>
</p>

<table>
  <tr>
    <td width="33%" valign="top" align="center">
      <img src="dok/gambar/klip/sunset-rail.webp" width="250" alt="Voriella building a three-lane 3D runner game, then the game being played"><br>
      <b>A 3D runner</b><br>
      One sentence in, a playable game out, in about a minute and a half.
    </td>
    <td width="33%" valign="top" align="center">
      <img src="dok/gambar/klip/widget.webp" width="250" alt="Voriella making an animated rocket clock widget that ends up on the home screen"><br>
      <b>A living widget</b><br>
      A rocket clock, then a request to make it wider.
    </td>
    <td width="33%" valign="top" align="center">
      <img src="dok/gambar/klip/docker.webp" width="250" alt="Voriella hosting an aquarium website in Docker, opened in the phone browser"><br>
      <b>A website in Docker</b><br>
      The container runs on the phone, and so does the browser showing it.
    </td>
  </tr>
  <tr>
    <td width="33%" valign="top" align="center">
      <img src="dok/gambar/klip/sketchbook.webp" width="250" alt="Voriella opening Sketchbook and drawing a cat face line by line"><br>
      <b>A drawing in another app</b><br>
      It opens Sketchbook, asks once, and draws the cat itself.
    </td>
    <td width="33%" valign="top" align="center">
      <img src="dok/gambar/klip/pocong.webp" width="250" alt="A spooky side-scrolling game with a hopping ghost, graves, and a flying ghost"><br>
      <b>A ghostly dino run</b><br>
      Starring the <i>pocong</i> and the <i>kuntilanak</i>, two ghosts from Indonesian folklore.
    </td>
    <td width="33%" valign="top" align="center">
      <img src="dok/gambar/klip/focus-tree.webp" width="250" alt="A focus timer screen in which a sprout grows into a fruit tree"><br>
      <b>A focus timer</b><br>
      The tree grows while you work. The 1-minute option came from a follow-up request.
    </td>
  </tr>
</table>

<p align="center">
  Recorded on a real phone. Waiting time is cut or sped up, and sped-up parts are labeled.
</p>

Voriella runs its own Ubuntu, with Docker, inside your phone. It uses that space to do real work: write and run programs, host a small website, or build you a
new home screen widget. It remembers what you tell it, and with your permission it can tap through other apps for you.

The name joins *void* and *Oriella*: light born out of emptiness.

## What it can do

- **Design home screen widgets.** Ask for "an animated battery widget" and it draws one, checks how it looks, and offers to place it on your home screen.
- **Run Docker containers.** Ask for a small website and it can start one in a container, then open it in your phone's browser. There is a screen for managing
  containers and images yourself.
- **Use other apps.** Turn on **Control phone** and it can read the screen, tap, type, and scroll in other apps.
- **Build its own screens.** Trackers, small tools, simple games. They are saved in the app and open without asking the AI again.
- **Remember.** Its memory is a pair of plain text files that you can read and edit.
- **Trade files with you.** Attach photos or any file, up to six at a time. It sees the pictures, opens the files in its workspace, and hands back what it makes: an edited photo, a PDF, a spreadsheet. You choose whether to save, open or share it. You can also share to it from the gallery or any other app.
- **Listen offline.** Speech is turned into text on the phone. Set it as your default assistant and it can answer to "Hei Voriella".
- **Greet the charger.** As your default assistant, it shows up for a few seconds with the battery level when you plug in an unlocked phone. You can turn this off, or have it on the lock screen too. Describe another animation and it designs that one for you.
- **Work on a schedule.** It can wake itself up to six times a day to do something you asked for. Some phones delay this until you open the app.
- **Evolve.** Ask for a change to the app itself and it edits its own source code, tests it, and builds it on your phone. Each result becomes a branch on an evolution tree, where you can switch, grow, or delete branches. The original always stays at the root, and the app returns to it if a change keeps crashing. New releases are merged into your branches, so what you asked for stays. Needs Android 11 and about 1.5 GB of storage.
- **Suggest its next step.** Turn on **Automatic evolution** and it reviews your recent requests every 1, 3, or 7 days and may suggest one change to itself. Nothing is changed until you agree. It is off by default, and uses your AI service when on.
- **Update itself.** It checks GitHub for new releases and installs them over Wi-Fi when you are not using it. You can turn this off.
- **Speak your language.** The app comes in English and Indonesian. Ask for another language and it translates the app itself.

It also has a human form and a spirit form. You choose.

<p align="center">
  <img src="dok/gambar/voriella-spirit.gif" width="128" alt="Voriella's spirit form, a small purple hooded ghost, waving">
</p>

## What you need

- Android 10 or later on a 64-bit ARM (arm64) phone.
- At least 2 GB of free storage. The first setup downloads about 250 MB.
- One AI service:

| Service | What you need |
|---|---|
| ChatGPT | A Go, Plus, Pro, or Business plan. You sign in through your browser, with no API key. |
| Claude | An Anthropic API key. If the key covers a whole organization, you also need a workspace ID. |
| Your own server | Any address that speaks the OpenAI chat completions format. |
| Gemma 4 E2B, on the phone | A one-time 2.5 GB download and a phone with 6 GB of memory or more. It works offline and nothing you say to it leaves the phone. It is a small model with fewer tools: no workspace, no evolving. |

Your use counts toward your ChatGPT plan, or is billed by the service you choose.

> [!NOTE]
> Voriella is young. So far it has been tested on one phone, an Infinix X6853 with Android 16. Reports from other phones are very welcome.

## Install

1. Download `voriella.apk` from [Releases](../../releases) and open it on your phone. Android will ask you to allow installs from that source.
2. Open Voriella and choose your AI service.
3. When it offers to set up its workspace, tap **Set up**. This happens once and downloads Ubuntu, Python, Docker, and the agent engine.
4. Ask for something.

To let it use other apps, open **About it** and turn on **Control phone**. If Android says the setting is restricted, open the phone's settings page for Voriella, allow
restricted settings from the menu in the corner, and try again.

## Things to try

- "Make me an animated battery widget"
- "Run a small website in Docker and open it"
- "Make an aquarium screen where I can feed the fish"
- "Open the clock and set a 5 minute timer"
- "Remember that I drink my coffee without sugar"

## Privacy and safety

- **What leaves your phone.** Your messages, and the results of the work done for them, go to the AI service you choose. With **Control phone** on, that includes the text and pictures of the
  screens it works with.
- **Your keys stay out of its reach.** API keys and the ChatGPT sign-in are encrypted with Android Keystore. The app adds them as each request leaves, so the workspace never sees them.
- **The workspace is separate.** It runs in [gVisor](https://gvisor.dev) and cannot see your files, your other apps, or your home network. It does have internet access, which you can turn off.
- **It asks first.** Opening a port or reading your location always needs your approval. In other apps, buttons that look like sending, buying, or deleting do too.
- **Some things are off limits.** Banking apps, digital wallets, passwords, and the phone's settings are blocked in **Control phone**, which also turns itself off when it is not in use.

- **Evolved code is trusted code.** A branch you choose to use runs as part of the app, with everything the app can reach. The AI is told not to loosen the limits above, but nothing else checks that.

These limits are enforced by the app, not by the AI. They are not perfect: risky buttons and banking apps are recognized by name, so an unusual one can slip through. Inside its own
workspace Voriella acts freely without asking. Text on a web page could also trick it into sending out something it remembers, so do not give it secrets.

## How it works

| Part | What it does |
|---|---|
| App (`app/`) | Plain Java. Holds the keys, asks for permission, and draws the widgets. |
| Workspace | Ubuntu in gVisor, running as an ordinary app process. |
| Linux agent (`agen/`) | A small Go program that starts the workspace and Docker. |
| Agent engine | [Pi](https://github.com/earendil-works/pi), running inside the workspace. |
| Bridge (`asisten/`) | Connects Pi to the app, so each phone tool goes through the app's checks. |

Widgets are data, not code: a list of shapes and formulas that the app draws. The comments in the code are in Indonesian.

## Build

`skrip/bangun.sh` runs the tests and writes `dist/voriella.apk`. It needs Docker, the Android SDK in `/opt/android-sdk`, a signing key of your own, and a build image named `voriella-bangun:img`.
The recipe for that image is not in this repository yet, so building it yourself takes some extra work for now.

## Support

Voriella is free and built by one person. So far it has only been tested on one phone, so the most useful help is a [report](../../issues) of how it runs on yours. If you like it, a star helps others find it.

## License

Voriella is licensed under the [GNU GPL v3](LICENSE). The look of the app was inspired by [dsh-Go](https://github.com/ccch1mneyyy/dsh-Go); the code is its own.

It includes or downloads work by others. Their license texts are in [`lisensi`](lisensi):

| Part | License |
|---|---|
| gVisor, modified (`app/gvisor`: `librunsc`, `libgv_*`, `libjaring`) | [Apache-2.0 and others](lisensi/gVisor.txt) |
| TinyASR and its models (`app/suara`) | [Apache-2.0](app/suara/TinyASR-LICENSE.txt) |
| Silero VAD (`app/suara/silero_vad.onnx.gz`) | [MIT](lisensi/Silero-VAD.txt) |
| A2UI screen components, their libraries, and Material Icons (`layar`) | [Apache-2.0 and others](lisensi/layar.txt) |
| Figtree typeface (`app/font`) | [OFL 1.1](app/font/Figtree-OFL.txt) |
| LiteRT-LM, which runs Gemma (`app/gemma`) | [Apache-2.0](lisensi/LiteRT-LM.txt) |
| Gemma 4 E2B, downloaded only if you choose it | Apache-2.0 |
| Pi, the agent engine, downloaded during setup | MIT |
| Ubuntu, downloaded from ubuntu.com | Each package's own license |

Voriella is an independent project and is not affiliated with OpenAI, Anthropic, Google, or Docker.
