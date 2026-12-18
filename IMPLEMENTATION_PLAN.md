# Implementation Plan

## Stage 1 — Foundation (starter included)
- Native Kotlin Android project and Compose entry screen
- Room transaction table and DAO
- CAD cents-based money utility
- XLSX and PDF exporter classes
- Unit tests for money parsing and report totals

## Stage 2 — Complete data workflows
- Add edit/delete with confirmation and undo
- Add transaction date picker, merchant, payment method and search/filter
- Add category management and schema migration tests
- Replace silent failures with visible validation/error states

## Stage 3 — Export integration
- Add ACTION_CREATE_DOCUMENT for `.xlsx` and `.pdf`
- Query transactions by selected date range
- Run export on Dispatchers.IO
- Add export progress, cancellation/error reporting and Android integration tests
- Validate generated XLSX by reopening workbook and checking rows/totals
- Validate PDF page count and extracted/rendered content in tests

## Stage 4 — Reports and budgets
- Monthly dashboard and trend/category summaries
- Category and overall budgets with alerts
- Recurring transactions with idempotent scheduling

## Stage 5 — Backup/restore
- User-initiated encrypted backup file
- Integrity/version checks and confirmation before restore
- Atomic restore and recovery/error handling

## Stage 6 — Release quality
- Database migration coverage
- Accessibility and font-scaling checks
- Offline and large-history tests
- Privacy/security review
- Signed release build and Play Store preparation
