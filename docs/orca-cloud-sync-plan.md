# Orca Cloud preset sync plan

## Scope and current evidence

Add an optional connection that downloads the user's filament and process presets from upstream Orca Cloud. Start with manual refresh and read-only access. Keep the local libraries usable offline. Imported presets must not change the active process or filament assignments automatically.

Orca Cloud and Snapmaker Cloud are separate services. Snapmaker account presets are not assumed to exist in upstream Orca Cloud. Confirm which desktop service the contributor uses before promising access to their presets.

Checked on 2026-12-07. In [OrcaSlicer issue 14028](https://github.com/OrcaSlicer/OrcaSlicer/issues/14028), maintainer SoftFever welcomes third-party access to each user's own profiles. Integrators describe device authorization, dedicated public client IDs, `sync:read`, and `/api/v1/external/sync/pull`. Those implementation details are reports from integrators, not a complete API contract. Obtain the External App Pairing guide and our own client ID before implementing the production connection.

The [Orca Cloud guide](https://cloud.orcaslicer.com/wiki/) describes account-based preset synchronization. Snapmaker off-LAN printing remains under F80 in [the backlog](../BACKLOG.md). This plan does not enable Snapmaker endpoints or depend on Snapmaker permission.

## Implementation sequence

1. Request a dedicated public client ID for U1 Slicer Orca and the External App Pairing guide from the Orca Cloud team. Confirm mobile-client support, API versions, token rotation, revocation, pagination, deletion records, and rate limits. Do not reuse another application's registration.
2. Add `OrcaCloudClient` for device authorization and read-only preset downloads. Use the documented HTTPS endpoints with an identifiable application User-Agent. Model disconnected, awaiting approval, connected, refreshing, and expired states. Honor server polling intervals, expiry, denial, cancellation, and retry delays. Use the system browser for approval. The app never collects the account password.
3. Add `OrcaCloudTokenStore` with Android Keystore encryption. Exclude tokens from backups, logs, and exported diagnostics. Serialize refresh-token rotation. Cancel an outstanding pairing when disconnected, clear local credentials, and revoke access when the documented API supports revocation. An account change must not reuse the previous account's synchronization state.
4. Add `OrcaCloudSyncRepository` to retain remote account ID, profile ID, revision or content hash, local record ID, and last imported hash. Stage downloads before committing. Feed profiles and their available parents through `OrcaProfileBundleImporter`. Report missing dependencies and unsupported preset variants before any library update. Do not import cloud machine profiles in the first version.
5. Add Settings controls for Connect, Refresh presets, status, last successful refresh, and Disconnect. Show a preview of additions, changes, conflicts, and unsupported profiles. Require an explicit selection before the first import. Keep cloud-derived profiles identifiable in each library.
6. Add repeatable updates after the first import. Match by remote ID and account, never by display name alone. Update an imported copy only when its local content still matches the last imported hash. For a local edit, offer Keep local or Replace with cloud. Keep local copies when a remote profile disappears and mark their cloud source as removed. Disconnect keeps local copies.
7. Consider optional scheduled refresh only after manual refresh works. Use WorkManager with network constraints and server retry guidance. Retain the previous libraries after network failures, incomplete downloads, or expired authentication. Two-way uploads require a separate design and any additional service scopes.

## Validation and completion criteria

Use recorded responses and MockWebServer for authorization approval, denial, timeout, cancellation, token expiry, refresh rotation, revocation, rate limiting, and account isolation. Test interrupted downloads, pagination, missing parents, duplicate names, changed revisions, local edits, and remote deletions. Repeating a refresh must create no duplicate local records.

Test persistence and migration of source mappings in Room and DataStore. Verify that a failed refresh leaves both libraries and active selections unchanged. Instrument the connect, preview, conflict, disconnect, and offline flows on an approved ARM64 phone. Inspect backup and diagnostic output for credentials. Complete an account-authorized integration check against Orca Cloud after registration and confirm that only that account's profiles are accessible.

Production prerequisites are our own app registration and a confirmed API contract. Local preparation can proceed with mock responses. No contact with the Orca team or live account pairing has been performed as part of this plan.
