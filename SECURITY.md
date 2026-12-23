# Security

Please do not report real chat messages, account identifiers, device identifiers, access tokens, or other sensitive data in public issues.

When reporting a security issue, include the affected version, impact, minimal reproduction steps, and sanitized logs. See `docs/PRIVACY.md` for the data model and network boundaries.

## Scope notes

- The Android app requests `INTERNET` only to reach a user-configured private-network Bridge. Bridge URLs are validated as localhost or RFC1918/private addresses.
- The desktop app and Bridge connect to a user-installed OneBot v11 gateway. NapCat, SnowLuma and similar gateways are third-party software that may hook QQ and have their own risk model; they are not maintained or distributed by this project.
- Local Bridge and desktop APIs use bearer tokens stored under `%LOCALAPPDATA%`. Keep `bridge-config.json` private and never commit `config/` directories.
- Do not use this project to bypass QQ login, security checks, rate limits, or access controls.
