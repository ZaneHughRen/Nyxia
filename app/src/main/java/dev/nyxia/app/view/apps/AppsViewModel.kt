package dev.nyxia.app.view.apps

import android.util.Log
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import dev.nyxia.app.bean.AppInfo
import dev.nyxia.app.data.AppsRepository
import dev.nyxia.app.view.base.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class AppsViewModel(private val repo: AppsRepository) : BaseViewModel() {

    val appsLiveData = MutableLiveData<List<AppInfo>>()

    val resultLiveData = MutableLiveData<String>()

    val launchLiveData = MutableLiveData<Boolean>()

    
    val updateSortLiveData = MutableLiveData<Boolean>()
    private var loadJob: Job? = null

    fun getInstalledApps(userId: Int) {
        getInstalledAppsWithRetry(userId, maxRetries = 0)
    }

    fun getInstalledAppsWithRetry(userId: Int, maxRetries: Int = 3) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            for (attempt in 0..maxRetries) {
                val loaded = withContext(Dispatchers.IO) {
                    runCatching { repo.getVmInstallList(userId, appsLiveData) }.getOrDefault(false)
                }
                if (loaded) return@launch
                if (attempt < maxRetries) {
                    Log.d("AppsViewModel", "No apps loaded, retrying... (${attempt + 1}/$maxRetries)")
                    delay(1000L)
                }
            }
        }
    }

    fun install(source: String, userID: Int) {
        launchOnUI {
            repo.installApk(source, userID, resultLiveData)
        }
    }

    fun unInstall(packageName: String, userID: Int) {
        launchOnUI {
            repo.unInstall(packageName, userID, resultLiveData)
        }
    }

    fun clearApkData(packageName: String,userID: Int){
        launchOnUI {
            repo.clearApkData(packageName,userID,resultLiveData)
        }
    }

    fun launchApk(packageName: String, userID: Int) {
        launchOnUI {
            repo.launchApk(packageName, userID, launchLiveData)
        }
    }

    fun updateApkOrder(userID: Int,dataList:List<AppInfo>){
        launchOnUI {
            repo.updateApkOrder(userID,dataList)
        }
    }
}