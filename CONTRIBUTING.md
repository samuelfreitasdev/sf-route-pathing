[Português](CONTRIBUTING.pt-BR.md)

# Contributing

Thank you for wanting to help. This page says how to report a problem and how to send a change.

## Reporting a problem or suggesting a feature

Open an [issue](https://github.com/samuelfreitasdev/sf-route-pathing/issues) (a note in the project's list of pending
items). Search first: the ideas already listed are there. For a security problem, **do not open an issue**: follow the
[security policy](SECURITY.md).

For a new feature, talk about it in an issue before writing code, so that work is not wasted.

## Sending a change

1. Make a copy of the repository (*fork*) and a branch (a separate line of work) from `main`.
2. Install what the [README](README.md) lists and run `make setup`.
3. Make the smallest change that solves the problem, with tests for the new behavior.
4. Run `make check` (formats, compiles and tests; it needs Docker). If you changed the iPhone app, also run
   `make ios-test`.
5. Open a *pull request* (a request to bring your change into the project). GitHub then repeats these checks on a clean
   copy (*continuous integration*, or CI); they must pass. The iPhone
   checks run on a pull request only when it changes `ios/`, the `Makefile` or the CI file, since GitHub can take many
   minutes to hand out a Mac; they always run on `main`.

## Conventions

- Code, identifiers, commit messages and pull request titles in English.
- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org), such as `fix(web): …`.
- Documentation exists in two languages, `X.md` (English) and `X.pt-BR.md` (Portuguese). Change one, change the other.
- Kotlin and Gradle files are indented with tabs. Dependency versions live in `backend/gradle/libs.versions.toml`.
- `backend/libs/route-core` never depends on frameworks. See the [system design](docs/architecture.md).

## Personal data

GPS positions are personal data. **Never** put real recordings, keys or passwords in an issue, a commit or a test. Use
made-up data: `make simulate` invents trips.

## License and conduct

What you send is distributed under the [Apache License 2.0](LICENSE). Everyone taking part follows the
[code of conduct](CODE_OF_CONDUCT.md).
