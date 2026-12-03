package app.kiloquest.car

import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import app.kiloquest.BuildConfig

class KiloQuestCarService : CarAppService() {
    // Debug erlaubt Entwicklungs-Hosts (DHU); Release akzeptiert nur vertrauenswürdige Hosts.
    override fun createHostValidator(): HostValidator =
        if (BuildConfig.DEBUG) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(this)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = KiloQuestSession()
}
