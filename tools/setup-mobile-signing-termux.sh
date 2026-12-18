#!/usr/bin/env bash
# Run on your own Android device in Termux. No root required.
set +x
set -euo pipefail
umask 077
repo=zenzehar/Soky-Tube
alias=sokytube-mobile
pin_name=SOKY_MOBILE_CERT_SHA256
key_dir="$HOME/SokyTubeSigning"
key_file="$key_dir/sokytube-mobile.p12"
cert_file="$key_dir/sokytube-mobile-cert.der"
fail() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
for cmd in gh keytool sha256sum base64; do
  command -v "$cmd" >/dev/null || fail "Missing $cmd. Run: pkg install gh openjdk-17 coreutils"
done
if ! gh auth status --hostname github.com >/dev/null 2>&1; then
  gh auth login --hostname github.com --web --git-protocol https
fi
owner="$(gh api user --jq .login)"
[[ "${owner,,}" == zenzehar ]] || fail "Signed in as $owner. Switch to the zenzehar GitHub account before continuing."
pin="$(gh variable list -R "$repo" --json name,value --jq '.[] | select(.name == "SOKY_MOBILE_CERT_SHA256") | .value')"
secret_names="$(gh secret list -R "$repo" --json name --jq '.[].name')"
if [[ -n "$pin" && ! "$pin" =~ ^[[:xdigit:]]{64}$ ]]; then
  fail "Existing certificate pin invalid. No changes made."
fi
if [[ -z "$pin" ]] && grep -Eq '^SOKY_MOBILE_(KEYSTORE_B64|STORE_PASSWORD|KEY_PASSWORD)$' <<< "$secret_names"; then
  fail "Signing secrets exist without a certificate pin. No changes made."
fi
mkdir -p "$key_dir"
chmod 700 "$key_dir"
new_key=0
if [[ ! -f "$key_file" ]]; then
  [[ -z "$pin" ]] || fail "Restore the previously pinned keystore to $key_file. Do not generate a replacement."
  new_key=1
fi
trap 'unset SOKY_SETUP_PASSWORD confirmation' EXIT
echo "Keystore: $key_file"
echo "Use a strong password saved in your password manager (24-128 letters, digits, - or _)."
if (( new_key )); then
  read -r -s -p 'Choose keystore password: ' SOKY_SETUP_PASSWORD; echo
  read -r -s -p 'Confirm password: ' confirmation; echo
  [[ "$SOKY_SETUP_PASSWORD" == "$confirmation" ]] || fail "Passwords do not match."
  unset confirmation
else
  read -r -s -p 'Existing keystore password: ' SOKY_SETUP_PASSWORD; echo
fi
[[ "$SOKY_SETUP_PASSWORD" =~ ^[A-Za-z0-9_-]{24,128}$ ]] || fail "Password does not meet the stated requirements."
export SOKY_SETUP_PASSWORD
if (( new_key )); then
  keytool -genkeypair -storetype PKCS12 -keystore "$key_file" -alias "$alias" -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 36500 -dname 'CN=Soky Tube Mobile, O=Soky Tube' -storepass:env SOKY_SETUP_PASSWORD -keypass:env SOKY_SETUP_PASSWORD
fi
chmod 600 "$key_file"
keytool -exportcert -storetype PKCS12 -keystore "$key_file" -alias "$alias" -storepass:env SOKY_SETUP_PASSWORD -file "$cert_file"
fingerprint="$(sha256sum "$cert_file" | cut -d' ' -f1)"
[[ -z "$pin" || "${pin,,}" == "$fingerprint" ]] || fail "Local certificate does not match the existing pin. No secrets changed."
printf '%s\n' "$fingerprint" > "$key_dir/CERTIFICATE_SHA256.txt"
printf 'Public certificate SHA-256: %s\n' "$fingerprint"
echo "Save an encrypted offline backup of the keystore; keep its password separately."
read -r -p "Register this existing key in encrypted Actions secrets for $repo? Type YES: " answer
[[ "$answer" == YES ]] || fail "Cancelled. Local key retained."
if [[ -z "$pin" ]]; then
  gh variable set "$pin_name" -R "$repo" --body "$fingerprint"
fi
base64 -w 0 "$key_file" | gh secret set SOKY_MOBILE_KEYSTORE_B64 -R "$repo"
printf '%s' "$SOKY_SETUP_PASSWORD" | gh secret set SOKY_MOBILE_STORE_PASSWORD -R "$repo"
printf '%s' "$SOKY_SETUP_PASSWORD" | gh secret set SOKY_MOBILE_KEY_PASSWORD -R "$repo"
unset SOKY_SETUP_PASSWORD
echo "SUCCESS: Permanent signing credentials configured. Never regenerate or delete the key."
echo "IMPORTANT: Termux uninstallation erases its private files. Back up the password-protected .p12 separately."
echo "Tell the developer setup is complete so the signing verification build can be rerun."
