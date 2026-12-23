# Selling Premium in Myket

How to get from the code to an app that people can pay for. Steps 1 to 3 can only be done by the owner of the app.

## What is sold

| Free | Premium |
|---|---|
| 250 tokens to start with | Unlimited drawings |
| Max quality | Also Ultra and Ultra Max |
| Templates without the *Premium* label | All templates |

Premium is **paid once and lasts 30 or 365 days**. It does not renew by itself, because Myket only sells single products.
The app says so before the payment. When the time is over, the user can buy again.

The purchase belongs to the user's Myket account. It comes back after installing the app again, and on another phone
with the same Myket account. No account in DoodleFlow is needed.

## 1. Developer account and products

1. Register as a developer at [developer.myket.ir](https://developer.myket.ir) and fill in the data for payments to you.
2. Create the app with the package name `com.doodleflow`. It cannot be changed later.
3. In the part for in-app payment, create two products and set their prices. The IDs must be exactly:

   | ID | Lasts |
   |---|---|
   | `premium_monthly` | 30 days |
   | `premium_yearly` | 365 days |

   If the panel asks for a kind, choose the **consumable** one. Otherwise nobody can buy a second time.
4. Copy the **public key (RSA)** of the app. It is one long line of letters and digits.
5. Optional: copy the **access token** from the settings of the panel. It is a secret, like a password.

Names in the panel may differ a little. Myket may show these parts only after a first version was uploaded.

## 2. Tell the server

Without this step Premium can still be sold. With it, your server checks each payment again, finds refunds, and the
dashboard shows sales. On the VPS:

```bash
nano /etc/doodleflow/server.env
```

Add at the end, with your own values and prices in Toman without commas:

```
MYKET_PUBLIC_KEY=MIGfMA0GCSq...
MYKET_ACCESS_TOKEN=...
PRICE_MONTHLY=99000
PRICE_YEARLY=790000
```

```bash
systemctl restart doodleflow
```

Open *Premium* in the dashboard. The notice that purchases are not checked must be gone.

When you change a price in Myket, change it here too. Purchases that are already listed keep their old price.

## 3. Build the app you upload

The normal test version (debug) has unlimited tokens and sells nothing. Never upload that one.

1. On the computer with Android Studio, open the file `gradle.properties` in the folder `.gradle` of your user (create it
   if it is missing) and add:

   ```
   doodleflow.myketPublicKey=MIGfMA0GCSq...
   doodleflow.serverUrl=https://admin.example.com
   ```

2. In Android Studio: *Build → Generate Signed App Bundle or APK → APK → Create new…*. Choose a place outside the project
   and strong passwords. Then choose *release*.
3. **Keep the key file and its passwords in two safe places.** Without them you can never update the app. Never put them
   in Git.

Raise `versionCode` in `app/build.gradle.kts` for each version you upload.

## 4. Before you publish

- Buy Premium once yourself on a real phone with Myket installed. Close the app and open it again; delete it and install it again. Premium must still be there.
- Tell Myket's reviewers, by a ticket in the panel, why the app needs the accessibility service: it draws the user's own
  picture on the canvas of an app the user chose, only after the user starts it. See
  [ACCESSIBILITY_INTEGRATION.md](ACCESSIBILITY_INTEGRATION.md).
- Publish a privacy text. [SERVER.md](SERVER.md) lists everything that is sent.
- Keep the credits in *Settings → About*. Drawings adapted from OpenMoji may be sold, but only with the credit and
  under the same licence.
- Say in the description what is free, and that Premium does not renew.

## How it is protected

- Myket signs each payment. The app and the server both check the signature with the public key.
- Offline, Premium lasts until its end. Setting the clock back does not extend it.
- If the server or Myket is away, users keep what they paid for.
- Somebody who changes the app itself can remove every lock, as with any app that works offline.

## When something is wrong

| What you see | Reason |
|---|---|
| No *Go Premium* in Settings | It is a debug build, or it was built without `doodleflow.myketPublicKey` |
| "Please install the Myket app" | Myket is not on this phone |
| "not available in Myket" or no prices | The product IDs differ, or the products are not active yet |
| "could not be verified" | The public key in the build belongs to another app |
| Sales are missing in the dashboard | The app was built without `doodleflow.serverUrl`, or `MYKET_PUBLIC_KEY` is missing on the server. They appear when those users open the app again |
