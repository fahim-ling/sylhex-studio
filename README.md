# SYLHEX Studio

> **SYLHEX** · `/ˈsɪl.hɛks/`  
> Public software release suite (**SYLHEX STUDIO RELEASES**) by **Fahim Ahmed** ([`fahim-ling`](https://fahim-ling.github.io/))

Public repository for open-source web applications, Android utilities, and upcoming **Google Play Store** releases under **SYLHEX** and **SYLHEX Studio**.

## Applications

### 1. SYLHEX Rivet (Android)
- **Category:** Offline-first Android utility
- **Overview:** Combines a habit tracker, focus timer, and built-in binaural beats locally on-device with no accounts or telemetry.
- **Download:** [SYLHEX STUDIO RELEASES →](https://www.google.com/search?q=https%3A%2F%2Fgithub.com%2Ffahim-ling%2Fsylhex-studio%2Freleases)

### 2. SYLHEX Research (Web)
- **Category:** Multilingual NLP Corpus Workbench
- **Overview:** Linguistic workbench for authoring, validating, and syncing Sylheti (`syl`) lexicons, 5-way parallel sentences, and Syloti Nagri script-preservation labs.
- **Live App:** [sylhex-research.ai.studio →](https://sylhex-research.ai.studio/) *(Core source maintained privately)*

### 3. SYLHEX Strategist (Web)
- **Category:** Modular Personal Workspace & AI Prompt Lab
- **Overview:** Offline-ready `Module → Section → Subsection` workspace (10 core modules plus 4 custom slots) for organizing study, projects, focus timers, and AI prompt experiments.
- **Live App:** [sylhex-strategist.ai.studio →](https://www.google.com/search?q=https%3A%2F%2Fsylhex-strategist.ai.studio%2F) *(Core source maintained privately)*

## Repository Structure

- `app/`: Android application source (Kotlin / Jetpack, Room schemas, ProGuard rules)
- `.github/workflows/`: Automated APK build and release workflow (`release-apk.yml`)
- `public/assets/`: Studio icons and visual assets
- `index.html`: Public GitHub Pages showcase for **SYLHEX Studio**

## Building Locally (Android)

1. Copy `.env.example` to `.env` if you need local environment variables.
2. Open the project in Android Studio or build a debug APK with Gradle:
   ```bash
   ./gradlew assembleDebug
   ```
3. Release APK signing in CI uses repository-level GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

## License

Open-source code and studio templates in this repository are licensed under the **MIT License**, unless noted otherwise for specific Play Store binaries or private submodules.

**Developer:** Fahim Ahmed (`fahim-ling`)  
**Portfolio:** [fahim-ling.github.io](https://fahim-ling.github.io/) · **GitHub:** [github.com/fahim-ling](https://github.com/fahim-ling) · **Contact:** `contact.fahim.ling@gmail.com`
