package app.boostz.ui

import androidx.compose.runtime.Composable

// Édition libre : aucun écran d'achat ni publicité. Les mêmes fonctions, avec leur contenu,
// se trouvent dans app/src/commerciale.

@Composable
fun EditionEffects(intro: Boolean) = Unit

@Composable
fun EditionHeaderIcon(open: () -> Unit) = Unit

@Composable
fun EditionStudioCard(open: () -> Unit) = Unit

@Composable
fun EditionPage(onBack: () -> Unit) = Unit

@Composable
fun EditionBanner() = Unit

@Composable
fun EditionGate(description: String, open: () -> Unit, content: @Composable () -> Unit) = content()

@Composable
fun EditionProfileNote() = Unit

@Composable
fun EditionStatusRow() = Unit

@Composable
fun editionLockLabel(): String? = null
