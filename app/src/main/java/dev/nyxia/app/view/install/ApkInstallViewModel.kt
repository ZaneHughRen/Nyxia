package dev.nyxia.app.view.install

import android.net.Uri
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore

/** Keeps an APK install running across configuration changes. */
class ApkInstallViewModel : ViewModel() {

    sealed class State {
        object Picking : State()
        object Installing : State()
        data class Finished(val successCount: Int, val total: Int, val error: String?) : State()
        object Done : State()
    }

    private val _state = MutableLiveData<State>(State.Picking)
    val state: LiveData<State> get() = _state

    fun install(userId: Int, uris: List<Uri>) {
        if (uris.isEmpty() || _state.value == State.Installing) return
        _state.value = State.Installing
        viewModelScope.launch {
            val (successCount, lastError) = withContext(Dispatchers.IO) {
                var ok = 0
                var error: String? = null
                uris.forEachIndexed { index, uri ->
                    if (!isActive) throw CancellationException("Install cancelled")
                    val position = index + 1
                    runCatching {
                        Log.i(TAG, "Installing APK $position/${uris.size}: userId=$userId")
                        val result = BlackBoxCore.get().installPackageAsUser(uri, userId)
                        if (result.success) {
                            ok += 1
                        } else {
                            error = result.msg
                            Log.w(TAG, "Install failed $position/${uris.size}: userId=$userId")
                        }
                    }.onFailure {
                        error = it.message
                        Log.e(TAG, "Install exception $position/${uris.size}: userId=$userId (${it.javaClass.simpleName})")
                    }
                }
                ok to error
            }
            _state.value = State.Finished(successCount, uris.size, lastError)
        }
    }

    fun consumeResult() {
        if (_state.value is State.Finished) _state.value = State.Done
    }

    companion object {
        private const val TAG = "ApkInstallImport"
    }
}
