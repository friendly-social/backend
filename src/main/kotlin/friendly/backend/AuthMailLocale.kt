package friendly.backend

sealed interface AuthMailLocale {
    fun subject(code: String, permission: TokenPermission): EmailSubject
    val resourceName: String

    data object En : AuthMailLocale {
        override fun subject(code: String, permission: TokenPermission) =
            when (permission) {
                Write -> EmailSubject(
                    "Friendly: Use FULL ACCESS code $code to login",
                )

                Read -> EmailSubject(
                    "Friendly: Use read-only code $code to login",
                )
            }

        override val resourceName = "/auth.email.en.html"
    }

    data object Ru : AuthMailLocale {
        override fun subject(code: String, permission: TokenPermission) =
            when (permission) {
                Write -> EmailSubject(
                    "Friendly: КОД ПОЛНОГО ДОСТУПА $code для входа",
                )

                Read -> EmailSubject(
                    "Friendly: код на только на чтение $code для входа",
                )
            }

        override val resourceName = "/auth.email.ru.html"
    }

    companion object {
        fun of(localeCode: LocaleCode): AuthMailLocale = when (localeCode) {
            is LocaleCode.En -> En
            is LocaleCode.Ru -> Ru
        }
    }
}
