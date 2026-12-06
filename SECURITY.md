# Security Policy

## Reporting a vulnerability

Please do not report security vulnerabilities in public issues or pull
requests. Use GitHub's **Report a vulnerability** option in the repository's
Security tab to send a private report. If private vulnerability reporting is
unavailable, contact a repository maintainer privately through GitHub.

Include steps to reproduce the issue, affected app version or commit, relevant
device and Android details, and any potential impact. Please avoid including
real user data or secrets in the report.

## Scope

Security reports are especially relevant to command construction, native PTY
handling, process control, and the root or Shizuku execution backends. These
backends can run commands with elevated privileges; only enable them on
devices and with authorization you trust.

The project is maintained on a best-effort basis. There is no guaranteed
response or remediation timeline.
