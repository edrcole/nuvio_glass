# Contributing to Nuvio Glass

Thanks for your interest in **Nuvio Glass** (`edrcole/nuvio_glass`), an unofficial community fork of **Nuvio One** (`zoga2o3-ops/Nuvio-One`) and **NuvioTV** (`NuvioMedia/NuvioTV`).

> **GPL-3.0 Fork Rights Notice:** Any contribution or Pull Request guidelines below apply only to Pull Requests submitted directly to this repository (`edrcole/nuvio_glass`). They do **not** restrict or limit your rights under the **GNU General Public License v3.0 (GPL-3.0)** ([LICENSE](LICENSE)) to copy, modify, fork, and redistribute the software.

---

## 1. Repository Structure & Branching

- The active development and release branch for Nuvio Glass is **`custom`**.
- Upstream improvements from `zoga2o3-ops/Nuvio-One` are synced carefully while preserving Nuvio Glass branding, Liquid Glass UI customizations, and legal notices (`LICENSE`, `MODIFICATIONS.md`, `THIRD_PARTY_NOTICES.md`, `PRIVACY.md`).

---

## 2. Guidelines for Pull Requests

1. **Keep scope focused:** Open one PR per bug fix or feature against `custom`.
2. **Preserve Liquid Glass & TV UX:** Test changes on Android TV / Google TV D-pad navigation (focus handling, no regressions on Android 14+ and legacy Android TV devices).
3. **Preserve attributions and licenses:**
   - Do not remove existing copyright headers, `LICENSE`, `MODIFICATIONS.md`, or `THIRD_PARTY_NOTICES.md`.
   - If you add a new dependency, font, native binary, or asset, document its license and attribution in `THIRD_PARTY_NOTICES.md` and `LicensesAttributionsScreen.kt`.
4. **Never commit secrets:** Do not commit `local.properties`, keystore files, API keys, or OAuth client secrets.
5. **Follow code style:** Follow Kotlin conventions, clean Compose state management, and verify compilation before submitting.

---

## 3. Upstream Contributions

If your change fixes a core issue inherited from **Nuvio One** or **NuvioTV** that is unrelated to Nuvio Glass's custom UI, consider also reporting or contributing it upstream so the whole community benefits.
