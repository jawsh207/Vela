# Vela keeps no reflection-based entry points, so the default optimized rules are enough.
# Compose and DataStore ship their own consumer rules.
-dontwarn org.jetbrains.annotations.**

# slf4j (pulled in by the article reader's Readability4J) looks for an optional logging
# backend that isn't there; it falls back to doing nothing.
-dontwarn org.slf4j.impl.**
