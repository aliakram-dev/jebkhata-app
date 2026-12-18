# The app uses no reflection, so the default Android rules are enough.

# Credential Manager finds its Google Play services provider by name, so keep it.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}
