package dev.nyxia.app.view.apps

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import dev.nyxia.app.bean.AppInfo
import dev.nyxia.app.data.AppsRepository
import dev.nyxia.app.view.base.BaseViewModel
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class AppsViewModel(private val repo: AppsRepository) : BaseViewModel() {

    val appsLiveData = MutableLiveData<List<AppInfo>>()

    val resultLiveData = MutableLiveData<String>()

    val launchLiveData = MutableLiveData<Boolean>()

    
    val updateSortLiveData = MutableLiveData<Boolean>()

    private var retryJob: Job? = null

    fun getInstalledApps(userId: Int) {
        launchOnUI {
            repo.getVmInstallList(userId, appsLiveData)
        }
    }
    
    
    fun getInstalledAppsWithRetry(userId: Int, maxRetries: Int = 3) {
        // viewModelScope launches on the main thread, so concurrent callers (including the
        // service-ready callback) are serialized here and only one load loop runs.
        viewModelScope.launch {
            retryJob?.cancelAndJoin()
            retryJob = coroutineContext[Job]
            var retryCount = 0
            while (true) {
                withContext(Dispatchers.IO) {
                    repo.getVmInstallList(userId, appsLiveData)
                }
                // Back on main after the repo's postValue has been delivered.
                if (!appsLiveData.value.isNullOrEmpty() || retryCount >= maxRetries) break
                retryCount++
                Log.d("AppsViewModel", "No apps loaded, retrying... ($retryCount/$maxRetries)")
                delay(1000)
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