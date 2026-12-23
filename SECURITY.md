# Security policy

## Supported versions

| Version | Supported |
|---|---|
| 0.1.x | Yes |
| Older | No |

Security fixes are released for the current 0.1.x line. Please reproduce the
issue with the latest release before reporting it.

## Reporting a vulnerability

Please **do not open a public issue** for a security problem.

Use GitHub's private vulnerability reporting:

1. Open the repository on GitHub.
2. Go to **Security** > **Advisories** > **Report a vulnerability**.

Include:

- the RadioTrail version (`Help` shows it, or the sidebar label),
- the Windows version and architecture,
- the affected component (GNSS, Wi-Fi, Bluetooth, cellular, map, installer),
- steps to reproduce and the expected impact,
- whether the issue is already public anywhere.

If private reporting is not enabled for the repository, contact the maintainer
through the contact address on the GitHub profile and ask for a private channel.

## Scope

RadioTrail is a local Windows desktop application. Relevant reports include, for
example:

- memory-safety problems in the JNA/WinRT bindings,
- unsafe handling of imported or exported files,
- privilege escalation through the "Restart as administrator" handoff,
- installer or update-chain problems,
- unintended network access or data leakage.

The following are usually not security issues:

- Windows SmartScreen warnings: current releases and local builds are unsigned (see the [code signing policy](CODE_SIGNING_POLICY.md)),
- missing code signing on builds you created yourself,
- denial of service caused by a local user with administrator rights,
- problems that require a compromised Windows installation.

## Disclosure

Please give the maintainer a reasonable amount of time to investigate and ship
a fix before publishing details. Credit is given in the release notes if you
want it.
