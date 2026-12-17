<h1 align="center">Boshi</h1>

<p align="center">
  <strong>Your app's email, on your own server.</strong>
</p>

<p align="center">
  <a href="https://boshi-demo.telleny.com/"><strong>Try it live</strong></a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="docs/configuration.md">Setup guide</a> ·
  <a href="docs/api.md">API guide</a> ·
  <a href="https://github.com/darkryh/boshi/issues">Get help</a>
</p>

<p align="center">
  <a href="https://boshi-demo.telleny.com/"><img src="docs/images/playground.png" width="820" alt="The Boshi mail playground: enter a recipient email and send a test message"></a>
</p>

Welcome! 👋 Boshi is an open-source SMTP server you run yourself. Your app hands it a message, and Boshi delivers it and tells you how it went.

The emails your app sends matter: the receipt, the password reset, the first hello to a new customer. With Boshi, they go out from your domain, through a server you control. Host it on your own VPS and make it yours.

## Why you'll like it

- **It's yours.** Your messages and their history stay in your own database.
- **It fits any app.** Send an email with one simple web request.
- **You always know what happened.** Check the delivery status for every recipient.
- **It keeps trying.** Boshi retries when a delivery hits a temporary problem.
- **It saves you work.** Reuse templates, add attachments, and send formatted HTML or plain text.

## Try it live

**[Open the Boshi playground →](https://boshi-demo.telleny.com/)**

Type your email address, confirm you're human, press **Send test email**, and look for a hello from Boshi in your inbox. There's nothing to install and no account to create.

The playground sends one ready-made message, up to two per day. Please use your own address, or one you have permission to contact. If nothing arrives after a few minutes, check your spam folder.

> [!NOTE]
> The playground is a small demo and may sometimes be offline. You can always run the same page on your own computer.

## Quick start

Run Boshi's playground locally, without a domain or an email account. You'll need [Docker](https://docs.docker.com/get-started/get-docker/) running, plus Java (JDK) 25, Python 3.9 or newer, and OpenSSL.

```sh
git clone https://github.com/darkryh/boshi.git
cd boshi
./run.sh jvm-preview
```

Open the link printed in your terminal and send your first message. **Nothing leaves your computer**, so you can use any example address. Press `Ctrl+C` when you're done, and the preview cleans up its database.

## Ready to send real email?

1. **[Set up your server](docs/configuration.md).** Connect your domain and database, and check that your hosting provider allows outgoing email.
2. **[Send your first email](docs/api.md).** Follow the guide, or import the ready-made [Postman collection](docs/Boshi.postman_collection.json).

## Built with

Boshi is powered by **[Katalyst](https://github.com/darkryh/katalyst)**, an open-source Kotlin framework for building backend services, from the same author. If you like how Boshi works, [take a look at Katalyst](https://github.com/darkryh/katalyst) for your next project.

It also relies on [Kotlin](https://kotlinlang.org), [Ktor](https://ktor.io), [PostgreSQL](https://www.postgresql.org) and [GraalVM](https://www.graalvm.org).

## Questions and contributions

Stuck, found a bug or have an idea? [Open an issue](https://github.com/darkryh/boshi/issues). Beginner questions are welcome, and so are small fixes to the docs.

Want to work on the code? Start with the [development guide](docs/development.md). To report a security problem, please follow the [security policy](SECURITY.md) instead of opening an issue.

## License

Boshi is free to use, change and share under the [Apache License 2.0](LICENSE).
