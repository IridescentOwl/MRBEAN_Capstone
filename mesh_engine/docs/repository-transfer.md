# Copying the mesh engine into the main MRBEAN repository

Copy prepared on 2026-10-24.

## Location and scope

The standalone project at `F:\projects\capstone\mrbean\mesh_engine` is copied into
`F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\mesh_engine`.
The directory name is `mesh_engine` to match the existing project name.

This brings the source trees together. It does not connect the Flutter frontend to
the native library, change the online backend, or commit either repository.
The existing `Frontend/` and `online-backend/` directories are left alone.

The copy includes current tracked and non-ignored untracked working files, not just
the last source commit:

- `engine/`: Android library source, resources, manifest and host tests.
- `harness/`: debug Android app, instrumentation tests, public lab trust assets.
- Gradle settings, build files, wrapper scripts and wrapper JAR.
- `scripts/` and `tools/`: build, lab provisioning, ingest server, evaluation and calibration tools.
- `docs/`: specifications, implemented architecture, walkthrough, phase guides,
  test evidence, raw evaluation data, paper sources and figures.
- `metrics-*`: phone measurements, including the pilot retained for audit history.
- Project README and project-local `.gitignore`.

The transfer manifest (`docs/repository-transfer-manifest.json`) records the source
SHA-256 of every copied file. It deliberately does not include itself.

## Excluded local files

The standalone `.git/` is not copied: the main repository will own these files.
Neither are `.tooling/`, `.gradle/`, any `build/` directory, `local.properties`,
IDE/Python caches, or generated `artifacts/` APKs. These are private, local or
reproducible outputs. In particular, private authority/recipient/ingest keys and
device-bound grants stay outside the main repository.

Public files `harness/src/debug/assets/lab/*-public.der` are copied. Public keys
are needed to build the debug app with the existing lab trust identity.

## Building from the new directory

Run commands from `MRBEAN_Capstone/mesh_engine`, not the main repository root.
The copied `scripts/env.ps1` expects a JDK 17 folder and Android SDK under this
directory's ignored `.tooling/`; follow the setup instructions in `README.md`.
Regenerate ignored `local.properties` with the SDK path for that machine.
The old toolchain is left in the standalone project and is not duplicated.

Existing documentation contains historical absolute paths to the standalone
project. Substitute the new mesh-engine directory when running those commands;
historical logs and evaluation provenance remain verbatim.

### Lab key continuity

On a fresh destination, `scripts/build.ps1` calls `lab-authority.ps1 initialize`.
If the private authority directory has not been provisioned, initialization makes
new lab keys and replaces the copied public trust assets. That changes the lab
trust identity: old records and grants will not be compatible with the new keys.

For continuity with existing test phones, an authorized developer must provision
the original private keys separately into the destination's ignored
`.tooling/lab-authority/` before initializing or running `build.ps1`. Keep the
original private keys safe in the standalone project; do not commit or share them
through Git. Otherwise deliberately start a new lab identity and provision test
phones again. Android APK signing identity also needs continuity for `adb install
-r`; the old debug signing environment was not copied.

## Verification and further integration

The transfer compares SHA-256 hashes for every selected file, checks the copied
Java sources against the evaluation run manifest, and verifies that changes in
the main repository outside `mesh_engine/` remain as they were before copying.
This is a file-transfer check, not a new Android build or device test.

Start reading with `docs/engine_walkthrough.md`; use
`docs/implemented_architecture.md` for implementation contracts and
`docs/evaluation/evaluation.md` for the research evidence.
