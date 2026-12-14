# Study folder sync (FolderSync)

Source: tickets `39-conflict-copies-and-sync-setup.md` and `47-sync-setup-for-the-usm-mirror.md`; `projects/ricknotes/docs/how-it-works.md` (Sync app, FolderSync behaviour); `projects/ricknotes/docs/decisions/0009-study-folder-mirrors-usm.md` and `0010-sync-deletions-on.md`.

## What it does

FolderSync maintains one two-way folder pair per Course folder (plus `_ricknotes/`) between the tablet's Study folder and Google Drive, running every 15 minutes with instant sync, Sync deletions on, Rename oldest on conflict, and excludes for `.tmp`, `.del`, `.versions`, and `needs review`.

## Drive

Needs the tablet: not checkable on the emulator. Two-way syncing requires the FolderSync app, Google Drive credentials, and network access on the tablet.

## Evidence

On the tablet with a throwaway FolderSync pair configured per `projects/ricknotes/docs/how-it-works.md`, confirm edits, renames, moves, and conflict copies sync as recorded in the FolderSync behaviour table without syncing `.tmp`, `.versions`, or `needs review`.

## Cleanup

No emulator resources are used. On the tablet, remove any throwaway FolderSync test pair before deleting the test folder.
