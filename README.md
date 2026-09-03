# TableTennisApp Packaging

This project is configured for two delivery modes:

1. **Fat JAR** via `maven-shade-plugin`
   - Output: `target/TableTennisApp-1.0-all.jar`
   - Requires a Java 25+ runtime on the machine that runs it.

2. **Self-contained Windows app image** via `jpackage`
   - Output: `target/dist/TableTennisApp/`
   - Includes its own runtime, so the target Windows machine does **not** need Java installed separately.
   - Download the zip file from the link https://drive.google.com/drive/folders/1JDabPD-ylH80S09x89RtYheghj4NQ-Ka?usp=sharing

## Build

```powershell
mvn clean package
```

This creates the shaded JAR in `target/`.

## Create the Windows app image

Run the Windows packaging profile on a Windows build machine with JDK 25 installed:

```powershell
mvn -P windows-package clean package
```

The packaged launcher will be created in:

```text
target/dist/TableTennisApp/
```

Run the app from the generated launcher:

```powershell
.\target\dist\TableTennisApp\TableTennisApp.exe
```

## Notes

- `com.tt.MainApp` remains the application entry point.
- JavaFX is pinned to version `21`.
- The app stores its SQLite database under the user's local app data folder by default, which keeps the bundled app writable after installation.
- The `tt.db.url` system property still overrides the default database location for tests or custom deployments.

