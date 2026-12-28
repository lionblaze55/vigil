# Contributing

Bug reports and changes are welcome.

**Reporting a bug:** open an [issue](https://github.com/lionblaze55/vigil/issues) with your camera's
model and what you did, and attach the log from **Settings › Share log**. Logins are left out of it.

**Changing the code:** the [developer guide](docs/Developer-guide.md) covers setting up, how the app works,
and the steps for common changes. Before you push:

```
./gradlew styleFix testDebugUnitTest
python3 site/check_docs.py
```
