# Security Policy

## Reporting a vulnerability

Please report security issues privately via GitHub Security Advisories on
[terry2010/retrovid-android](https://github.com/terry2010/retrovid-android/security/advisories/new) rather than opening a public issue with exploit details.

Include the affected version, Android version/device, reproduction steps and impact. We aim to acknowledge reports within a reasonable time.

## Scope and design notes

- RetroVid Android's LAN server is intended for trusted local networks. Do not expose the streaming port to the public internet.
- Online relay uses loopback-range bridging so FFmpeg does not receive remote headers/certificates directly; update checks validate APK hashes from the HTTPS update endpoint.
- Release APKs are signed; signing keys are never committed to this repository.
