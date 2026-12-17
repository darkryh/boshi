# DNS, DKIM, SPF, DMARC and reverse DNS

Mail providers decide whether to trust an email by checking DNS records. Without them, mail from a new server goes to spam or is rejected. Explain them in plain words:

- **A record:** the address of the mail server's name (`mail.example.com` → `203.0.113.10`).
- **Reverse DNS (PTR):** the opposite direction, IP → name. Receivers expect `203.0.113.10` to point back to `mail.example.com`, and that name must match `SMTP_LOCAL_HOSTNAME`.
- **SPF:** a list of servers allowed to send for `example.com`.
- **DKIM:** a digital signature Boshi adds to every email; receivers check it with a public key published in DNS. It proves the email wasn't changed and really came from you.
- **DMARC:** tells receivers what to do when SPF or DKIM fail, and where to send reports.

Boshi only sends mail, so no `MX` record is needed for it. Keep whatever `MX` the domain already has for receiving mail.

## Records to publish

At the DNS host for `example.com` (replace values):

| Type | Name | Value |
| --- | --- | --- |
| A | `mail` | `203.0.113.10` |
| AAAA | `mail` | the server's IPv6, only if it sends over IPv6 |
| TXT | `@` | `v=spf1 ip4:203.0.113.10 ~all` |
| TXT | `boshi1._domainkey` | `v=DKIM1; k=rsa; p=<public key>` |
| TXT | `_dmarc` | `v=DMARC1; p=none; rua=mailto:dmarc@example.com` |

And at the **VPS provider**, set the PTR for `203.0.113.10` to `mail.example.com` (see the provider table in production-setup.md).

### SPF details

- A domain must have **only one** SPF record. If one exists (for example from Google Workspace), add Boshi's IP to it: `v=spf1 ip4:203.0.113.10 include:_spf.google.com ~all`.
- Add `ip6:<address>` if the server sends over IPv6.
- Start with `~all` (soft fail) and switch to `-all` once everything passes.

### DMARC details

Start with `p=none` to collect reports without affecting delivery. After a couple of weeks of passing results, move to `p=quarantine`, then `p=reject`. Gmail and Yahoo require a DMARC record for bulk senders.

## Create the DKIM key

Run on a trusted machine, then copy only what's needed:

```sh
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out dkim-private.pem
# For Boshi's settings file (one line):
openssl pkcs8 -topk8 -nocrypt -in dkim-private.pem -outform DER | base64 | tr -d '\n'; echo
# For the DNS record's p= value:
openssl rsa -in dkim-private.pem -pubout -outform DER 2>/dev/null | base64 | tr -d '\n'; echo
```

- Put the first output in `BOSHI_DKIM_PRIVATE_KEY_BASE64`, with `BOSHI_DKIM_ENABLED=true`, `BOSHI_DKIM_SELECTOR=boshi1` and `BOSHI_DKIM_DOMAIN=example.com`.
- Publish the second as `v=DKIM1; k=rsa; p=<output>` at `boshi1._domainkey.example.com`. Some DNS panels need long values split into quoted 255-character pieces; most do it for you.
- Store `dkim-private.pem` safely or delete it; the settings file already holds the key.
- The selector is just a label. To rotate keys, create a new pair with a new selector (`boshi2`), publish it, switch the settings, restart, and remove the old record a week later.
- `BOSHI_DKIM_DOMAIN` should be the domain in your From addresses, so DKIM lines up with DMARC.

## Check the records

DNS changes can take from minutes to a day to appear.

```sh
dig +short A mail.example.com
dig +short -x 203.0.113.10                     # must print mail.example.com.
dig +short TXT example.com | grep spf1
dig +short TXT boshi1._domainkey.example.com
dig +short TXT _dmarc.example.com
```

`scripts/check_setup.py` runs all of these, and also confirms that the published DKIM key matches the private key in the settings file.

The final proof is a real email: send one to a Gmail or Outlook address you own, open "Show original" (Gmail) or the message source, and look for `SPF: PASS`, `DKIM: PASS` and `DMARC: PASS`.
