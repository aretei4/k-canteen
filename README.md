# K-Canteen

Offline Android billing app for hotel canteens, tea stalls and tiffin centres.
Built to the *Hotel Canteen Billing App – Requirements v01* spec, Phase 1 (MVP).

Package `com.kps.kcanteen` · Kotlin · MVVM · XML + ViewBinding · raw SQLite
(`SQLiteOpenHelper` + DAOs, the same stack as K-Society) · minSdk 26 · AGP 8.2.2.

## Build

```
./gradlew assembleDebug          # APK at app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # bill arithmetic tests
```

`local.properties` points at the Android SDK and is not committed.

## What is in this build (Phase 1)

| Area | Covered |
| --- | --- |
| FR-1 First-run setup | Owner account + PIN, 3-step wizard (Profile → Tax & bill → Printer), GST mode (None / Registered / Composition), bill number format with yearly reset, Bluetooth or Wi-Fi printer with a test print |
| FR-2 Menu | Categories, items with Odia name, short code, half/full price, veg flag, availability switch, out-of-stock for the day, search by name or code, CSV import/export + sample template |
| FR-3 Orders | Dine-in (table), Takeaway, Room service (room), category tabs, tap-to-add grid, running cart bar, open orders that stay open, long-press for half/full and kitchen notes, cancel with a mandatory reason |
| FR-4 Billing | Subtotal, discount (% or amount), CGST/SGST split, round-off, bill preview exactly as the paper reads, reprint marked DUPLICATE, share as PNG |
| FR-5 Payments | Cash (with change), UPI, Card; optional static UPI QR printed on the bill |
| FR-6 Day-end | Sales, bill count, payment split, discounts, cancellations, open-order warning, cash count with short/excess, close locks the day, carries open orders forward, prints a summary and writes a backup |
| FR-7 Reports | Date range, day-by-day bar chart, item-wise, category-wise, payment-mode; export CSV, share PDF, print to the thermal printer |
| FR-8 Users & data | PIN login with hashed PINs, owner PIN gate on cancels and discounts, local backup/restore, 60-day offline trial through `LicenceCheck` |

## Deliberately not in this build (Phase 2 / 3)

KOT is wired end to end but only prints when **Settings → Printer → print KOT**
is on; split payments, Room credit, Due and the dues ledger, the GST report
tab, staff user management, and the K-Stay room-billing link are Phase 2/3.

Google Drive backup is behind the `DriveBackup` interface and reports
`NotConnected`; shipping it needs a Google Cloud OAuth client tied to the
release signing certificate. Until then **Backup → Save a copy** writes the
file anywhere the system picker offers, Drive included.

## Things worth knowing before changing code

**Money is paise.** Every amount in the database, the models and the slips is
a `Long` of paise. `Money` is the only place that turns paise into text.

**Bill arithmetic lives in `GstCalc`.** CGST and SGST are each rounded on
their own half of the rate, which is why 5% on ₹325.00 gives 8.13 + 8.13 and
not 8.12 + 8.13. `BillMathTest` pins this to the sample bill in the spec.

**A bill freezes its GST mode.** Changing the canteen from No GST to
registered never rewrites an old bill; `bill.gst_mode` is what reprints.

**Orders are written as they are taken.** The order row exists from the first
tap, so a dead battery costs nothing. Only the discount and the customer are
held in memory until the bill is written.

**Bills are never deleted** (FR-4.5). Cancelling sets a status and a reason so
the day-end still ties out.

**A CSV import only changes the columns it carries.** Matching is on name
plus category. A column the file leaves out keeps whatever the item already
has, so a spreadsheet that only fixes prices cannot erase the Odia names or
the non-veg flags. A column that is present but blank does clear that field.
Half prices can be set for the whole menu at once from **Menu → CSV → Set half
prices in bulk**, as a percentage of each full price.

**Business date, not calendar date.** A 1 a.m. order on a night shift belongs
to the previous day, up to the canteen's cutoff hour (default 05:00).

**Every create or edit starts with `canEdit()`.** When the trial ends the app
becomes view only; reports, exports, reprints and backups go on working. The
trial is offline (`Provider.LOCAL_TRIAL` in `LicenceCheck`), so only an app
update can end view-only mode. The library is `libs-maven/`, built from the
separate kps-license project.

**Odia on thermal paper.** Thermal printers have no Odia code page, so any
line containing non-Latin characters is drawn to a 1-bit bitmap and sent as a
raster strip; the rest goes out as fast printer text.

## Layout

```
database/   DbContract, AppDatabase, one DAO per area, Repo
model/      data classes and enums; amounts are paise
print/      Slip → EscPos bytes, the Bluetooth/TCP gateway, PNG/PDF rendering
backup/     file-level backup and restore, Drive interface
util/       Money, DateUtil, GstCalc, PinUtil, CsvUtil, Prefs
activity/   Splash, Login, Setup, Main, Order
fragment/   one per screen, plus the bottom sheets
```
