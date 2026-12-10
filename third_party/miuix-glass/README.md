# MIUIX glass experiment

Source: https://github.com/compose-miuix-ui/miuix/pull/423
Commit: ec4c96963abf206ab2f2b0253a5efca71ba28043
License: Apache-2.0, copyright headers retained.

Vendored material dependency closure from miuix-glass/src/commonMain, compiled against the app’s MIUIX 0.9.4-rc01. The unpublished PR is not consumed via an unpinned dependency. No navigation, popup, or icon components are forked.

Local adaptations include splitting GlassStyles.kt into a public forwarding object and four internal token holders, and guarding the API 33 shader overlay calls. The split groups the 35 annotated GlassStyle properties in source order, ten per holder. Every token value is retained. upstream-sha256.json records original file hashes.

The integration is now the pinned HyperModifier `hypermodifier/ui/material/glass/OfficialMiuixGlassMaterial.kt` adapter and material resolver. Navigation composition, optical parameters, shadows and feedback follow those imported components; Bilibili page ownership, native actions and content reservations remain host adapters. The former standalone experimental implementation has been replaced. After an official compatible artifact becomes available, remove this source directory and use the verified release.

