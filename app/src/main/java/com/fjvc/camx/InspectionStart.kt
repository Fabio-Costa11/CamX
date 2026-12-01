package com.fjvc.camx

/** O que fazer quando se toca em "Iniciar vistoria" com uma matrícula escrita. */
enum class StartAction {
    /** É a matrícula da vistoria guardada: continua-a. */
    CONTINUE_SAVED,
    /** Não há provas guardadas que se percam: começa já. */
    START_NEW,
    /** Há provas de outra matrícula: pergunta antes de as apagar. */
    CONFIRM_REPLACE,
}

/** Compara matrículas só pelas letras e algarismos: "aa 00 aa" e "AA-00-AA" são a mesma. */
fun samePlate(a: String, b: String): Boolean = plateKey(a) == plateKey(b)

private fun plateKey(plate: String) = plate.filter { it.isLetterOrDigit() }.uppercase()

fun decideStart(typedPlate: String, savedPlate: String, savedProofCount: Int): StartAction = when {
    savedPlate.isNotBlank() && samePlate(typedPlate, savedPlate) -> StartAction.CONTINUE_SAVED
    savedProofCount > 0 -> StartAction.CONFIRM_REPLACE
    else -> StartAction.START_NEW
}
