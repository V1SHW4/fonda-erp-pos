# Fonda ERP Solutions — Advanced Mobile POS & Business Management System

Offline-first native Android (Java + SQLite) POS and ERP application built strictly per the **Fonda ERP Solutions SRS**.

## Key Features
- **Light-Only Brand UI**: Crisp white background, black/navy typography & navigation, yellow (`#F9DC00`) primary accents matching the Fonda logo.
- **First-Launch Setup Wizard**: Shop profile, optional logo picker (app-managed local copy), currency (`LKR` default), timezone (`Asia/Colombo` default), receipt preview, PBKDF2-hashed PIN setup, optional opening cash/bank balances.
- **PIN Security & Mandatory Custom Numeric Keypad**: Salted `PBKDF2WithHmacSHA256` PIN hashing, progressive retry throttling, auto-lock timeout, sensitive-action PIN re-auth modal, and in-app numeric keypad preventing the Android soft keyboard on PIN/qty/price/discount/cash fields.
- **High-Speed Offline POS**: SKU/barcode lookup, camera barcode/QR scanning (ZXing), favorites, cart edits via custom keypad, price override audit, line & bill discounts, multiple simultaneous persistent **Held Bills**, cash/card/bank/credit checkout, collision-safe invoice sequencing (`INV-000001`).
- **Atomic SQLite Transactions**: Single-transaction posting for sales, payments, FIFO/FEFO batch stock movements, COGS, and balanced double-entry journals.
- **Inventory & Purchasing**: Product master, batch/expiry tracking, FEFO/FIFO allocation, PIN-protected stock adjustments, supplier CRUD, atomic purchase receipts.
- **Double-Entry Accounting**: Starter Chart of Accounts, immutable posted journals (unbalanced rejected), Trial Balance, Receipt/Payment/Expense/Transfer vouchers, PIN-authorized voucher reversals.
- **Reports & PDF Exports**: Sales Register, Stock & Valuation, Low-Stock, Trial Balance, P&L, Balance Sheet — exported to paginated A4 PDF with shop header and Fonda footer.
- **Analytics & Forecasting**: Today's KPIs, 7-day trend bar chart, and transparent 7-day moving-average forecast (explicitly discloses insufficient data when < 7 days).
- **Xprinter Receipt Printing**: `PrinterManager` abstraction supporting Bluetooth SPP & LAN/TCP (58mm/80mm ESC/POS), auto-print with failure recovery & safe reprint (never duplicates a sale).
- **Mandatory Developer Footer**: Every receipt, preview, and PDF includes:
  - `Developed by Fonda ERP Solutions`
  - `Contact: 077 079 6435`
- **Consistent Offline Backup & Restore**: `VACUUM INTO` SQLite snapshot + business logo packaged into a `.zip` archive via Android SAF, with PIN-authorized restore.

## Note on Scope
Per confirmation, **multi-device sync** (Appendix C) is excluded from this local SQLite-only release.

## Build Requirements
- JDK 17+
- Android SDK 35 (minSdk 24, targetSdk 35)
- Gradle 8.8

```bash
gradle assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`
