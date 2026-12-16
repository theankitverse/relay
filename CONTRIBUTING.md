# Contributing to Relay

Use [Issues](https://github.com/theankitverse/relay/issues) for reproducible bugs or feature requests. Use [private reporting](SECURITY.md) for security problems. Keep all examples synthetic.

1. Fork the repository and create a branch for one change.
2. Use Android SDK 35 and JDK 21. Run `./checks/run.sh` and `./gradlew assemblePilot lintPilot testPilotUnitTest`.
3. For a new prompt, include a fictional example, a duplicate, and a similar prompt that should stop automation. Add tests for unknown or sensitive prompts.
4. Describe the behavior, how you verified it and anything untested in the pull request.

Keep PIN entry in the bank dialog. Avoid automatic retries, inferred recipients and logging payment data. No real transaction is required for a contribution.
