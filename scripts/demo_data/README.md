# Demo data for the store screenshots

One SQL script per locale (stores, loyalty cards, products, 8 receipts in
November 2026), applied on top of `base.db`, a database with the current
schema and categories. Each script first deletes any existing demo rows.

The milk is in the beverages category with its volume in L (weight 1), so the
comparator shows it per litre.

Every locale has the same shape: 5 stores, the same totals (107.11 overall)
and milk in all 5 stores at 0.99 / 1.05 / 1.09 / 1.15 / 1.19.

The exception is zh-CN: prices x6 so they look real in yuan (642.66 overall)
and a sixth store, a northern chain, which takes receipt 5 (no milk in it).

## Load into the emulator

```sh
cp base.db /tmp/demo.db && sqlite3 /tmp/demo.db < fr-FR.sql
adb uninstall dev.josesantosl.scontrino
adb install app/build/outputs/apk/debug/app-debug.apk   # run-as needs a debuggable build
adb push /tmp/demo.db /data/local/tmp/demo.db
adb shell "run-as dev.josesantosl.scontrino sh -c 'mkdir -p databases; rm -f databases/scontrino_database*; cp /data/local/tmp/demo.db databases/scontrino_database'"
adb install -r app/build/outputs/apk/release/app-release.apk   # same key, data is kept
adb shell cmd locale set-app-locales dev.josesantosl.scontrino --locales fr-FR
```

Then set the currency in the app settings if it is not euro, and set the
emulator date to 30/11/2026 so "This month" shows the data.
