# CargoFlow Complete MVP

## Provider adapter contract
`.env` controls the adapter mode. Local mode uses sandbox implementations but preserves the same API boundaries expected by production providers.

- SMS: demo verification now; replace adapter using `SMS_PROVIDER`.
- Payments: sandbox card `4242...`; replace using payment credentials.
- Maps/geocoding: deterministic local route estimate; replace using map keys.
- Push: events persist as notifications; connect Firebase.
- Storage: local metadata; connect S3-compatible storage.
- KYC: instant sandbox verification; connect KYC provider.
- Insurance: fee calculation in sandbox; connect insurer API.

## Security work before public launch
- Replace demo auth with OTP and refresh tokens.
- Hash/rotate tokens and move secrets to secure storage.
- PostgreSQL migrations and transaction boundaries.
- HTTPS, reverse proxy, CORS allowlist and rate limits.
- Payment webhooks with signature verification.
- Signed upload URLs and malware scanning.
- Audit log, RBAC and admin console.
