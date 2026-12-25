# Contributing

Bug reports and changes are welcome.

**Reporting a bug:** open an [issue](https://github.com/lionblaze55/vigil/issues) with your camera's
model and what you did, and attach the log from **Settings › Share log**. Logins are left out of it.

**Changing the code:** start with the [developer guide](docs/Developer-guide.md). It covers setting
up, adding a setting or a camera brand, and tracking down a black picture. Before you push:

```
./gradlew styleFix testDebugUnitTest
```
