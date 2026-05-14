package com.example.hilter

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import javax.inject.Inject
import javax.inject.Singleton

// ==========================================
// ОСНОВНОЙ КОД
// ==========================================

@HiltAndroidApp
class MainApplication : Application()

// 1. СЕТЕВОЙ СЛОЙ
interface JsonPlaceholderApi {
    @GET("users/1")
    suspend fun getUser(): UserDto
}

data class UserDto(val name: String, val email: String)

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideRetrofit(): Retrofit = Retrofit.Builder()
        .baseUrl("https://jsonplaceholder.typicode.com/")
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    @Provides
    @Singleton
    fun provideApi(r: Retrofit): JsonPlaceholderApi = r.create(JsonPlaceholderApi::class.java)
}

// 2. СЛОЙ ДАННЫХ (DataStore)
val Context.dataStore by preferencesDataStore("user_prefs")

class LocalStorage @Inject constructor(@ApplicationContext context: Context) {
    private val ds = context.dataStore
    private val userNameKey = stringPreferencesKey("user_name")

    val userNameFlow = ds.data.map { it[userNameKey] ?: "Нет данных" }

    suspend fun saveName(name: String) {
        ds.edit { it[userNameKey] = name }
    }
}

// 3. РЕПОЗИТОРИЙ
class UserRepository @Inject constructor(
    private val api: JsonPlaceholderApi,
    private val local: LocalStorage
) {
    val userName = local.userNameFlow

    suspend fun refreshUser() {
        try {
            val remoteUser = api.getUser()
            local.saveName(remoteUser.name)
        } catch (e: Exception) {
            Log.e("UserRepository", "Refresh user failed", e)
            throw e
        }
    }
}

// 4. VIEWMODEL
@HiltViewModel
class MainViewModel @Inject constructor(
    private val repo: UserRepository
) : ViewModel() {

    // UI автоматически подписывается на изменения в DataStore
    val userName = repo.userName.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = "Загрузка..."
    )

    fun updateData() {
        viewModelScope.launch {
            try {
                repo.refreshUser()
            } catch (e: Exception) {
                Log.e("MainViewModel", "Update failed", e)
            }
        }
    }
}

// 5. UI
@Composable
fun MainScreen(vm: MainViewModel = hiltViewModel()) {
    val name by vm.userName.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "Пользователь из диска: $name")
        Button(onClick = { vm.updateData() }) {
            Text("Скачать с сервера")
        }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen()
                }
            }
        }
    }
}
