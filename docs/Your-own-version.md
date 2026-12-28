# Your own version

Vigil is free software under the [GPL-3.0](../LICENSE). You may change it and share your version. In
return, you share its source code under the same licence, and keep the copyright notices.

This page turns a copy into an app of its own, that can sit next to the original on a phone and gets its
updates from you.

1. **Copy the repository.** On GitHub, press Fork, then clone your copy.

2. **Choose an id.** In `app/build.gradle.kts`, change `applicationId` to something of yours, like
   `org.example.mycam`. Android tells apps apart by this, and it can never change once people have your
   app. Leave `namespace` and the Kotlin packages as they are; nobody sees those.

3. **Choose a name.** In `app/src/main/res/values/strings.xml` and `app/src/debug/res/values/strings.xml`. The
   camera list and the Settings screen also say "Vigil" in a few places; search for it. Please don't call it Vigil,
   so people know which one they have.

4. **Change the icon.** See [Change how it looks](Making-changes.md#change-how-it-looks).

5. **Point the updater at your repository.** That's `REPO` in `update/AppUpdater.kt`. If you forget this, your
   users are offered the original's updates, which won't install.

6. **Make your own signing key.** Do this once, and keep it forever:

   ```
   keytool -genkeypair -v -keystore my-release.keystore -alias my-key -keyalg RSA -keysize 4096 -validity 10000
   ```

   Store the file and its passwords in two safe places that aren't the repository.
   [Signing](Releasing.md#signing) says how the build finds them.

7. **Change the links.** The website and Ko-fi addresses are in `ui/SettingsScreen.kt`, `ui/Licenses.kt`,
   `site/template.html`, `site/pages/index.html` and `README.md`. `site/build.py` and `site/assets/site.js` have the
   repository's name.

8. **Switch on the website.** In your repository's settings on GitHub, under Pages, choose the `gh-pages`
   branch. It appears after the **Website** workflow has run once.

9. **Release it.** Set `versionCode` to 1 and `versionName` to what you like, start a fresh `CHANGELOG.md`, and
   follow [Releasing](Releasing.md).

To bring in later changes from the original, add it as a second remote:

```
git remote add upstream https://github.com/lionblaze55/vigil.git
git fetch upstream
git merge upstream/main
```
