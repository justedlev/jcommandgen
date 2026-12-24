# Release guide

## Publish a version

1. Set the new version in `pom.xml`, for example `1.1.0`. Use three numbers, because the Windows installer needs them.
2. Update the file name in the commands in `README.md` and `docs/development.md`.
3. Commit the change and merge it into `main`.
4. Push a tag with the same version:

   ```bash
   git tag v1.1.0
   git push origin v1.1.0
   ```

5. Wait for the **Release** workflow. It builds the `.exe`, `.deb`, and `.rpm` files and adds them to a draft release.
6. Download the installers from the draft and try them. Then publish the release.

The workflow stops if the tag and the version in `pom.xml` are different.

## Test the installers without a release

On GitHub, open **Actions**, choose **Release**, and click **Run workflow**. The installers are attached to the
finished run. This works once the workflow is on the `main` branch.

## Build an installer on your computer

An installer can only be built on the system it is for. You need JDK 25, with `JAVA_HOME` pointing to it, Maven, and
the tools for the package type:

| Type | System | Tools |
|---|---|---|
| `deb` | Ubuntu, Debian | `fakeroot` |
| `rpm` | Fedora and similar | `rpm-build` |
| `exe` | Windows, in Git Bash | WiX Toolset 3 |

```bash
packaging/build-installer.sh deb
```

The result is saved in `target/installer`.

## Good to know

- **Java runtime.** The installers include Java 25, which also runs the Minecraft servers by default. If a future
  Minecraft version needs a newer Java, change `java-version` in `.github/workflows/release.yml`.
- **Linux compatibility.** The Linux packages are built on the oldest Ubuntu version GitHub offers, because they depend
  on the library versions of the build system. A package built on a new system may not install on an older one.
- **Windows upgrades.** Never change `--win-upgrade-uuid` in `packaging/build-installer.sh`. Windows uses it to replace
  the previous version.
- **Signing.** The Windows installer is not signed. Signing needs a code signing certificate.
