package dev.nyxia.app.view.list

import androidx.lifecycle.MutableLiveData
import dev.nyxia.app.bean.InstalledAppBean
import dev.nyxia.app.data.AppsRepository
import dev.nyxia.app.view.base.BaseViewModel


class ListViewModel(private val repo: AppsRepository) : BaseViewModel() {

    val appsLiveData = MutableLiveData<List<InstalledAppBean>>()

    val loadingLiveData = MutableLiveData<Boolean>()

    @Volatile
    private var inFlight = false

    fun previewInstalledList() {
        launchOnUI { repo.previewInstallList() }
    }

    fun getInstallAppList(userID: Int) {
        if (inFlight) return
        inFlight = true
        launchOnUI {
            try {
                repo.previewInstallList()
                repo.getInstalledAppList(userID, loadingLiveData, appsLiveData)
            } finally {
                inFlight = false
            }
        }
    }
}
