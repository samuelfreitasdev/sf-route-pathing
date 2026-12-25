[Português](SECURITY.pt-BR.md)

# Security policy

## Reporting a vulnerability

A vulnerability is a flaw that someone could use to do harm. **Do not report it in a public issue.** Use the
[private report form](https://github.com/samuelfreitasdev/sf-route-pathing/security/advisories/new): only the maintainer sees it.

Say what happens, how to reproduce it and which version (commit) you used. Do not include real positions, keys or
passwords. This is a personal project: there is no promised response time, but reports are read and answered.

## Supported version

Only the latest code on `main` receives fixes.

## Before exposing the system

It was made to run on one machine. It has no HTTPS (the encryption of web addresses) yet, and port 8081, with health and
metrics, asks for no key. Do not publish it on the internet as it is.
