package com.example.tusumba.ui.objects

import com.example.tusumba.data.events.MyObjectsFailure
import com.example.tusumba.data.events.MyObjectsRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MyObjectsViewModelTest {
    private val repository = mockk<MyObjectsRepository>()

    @Before fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
        coEvery { repository.events() } returns emptyList()
        coEvery { repository.clubs() } returns emptyList()
    }

    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun loadFailureIsShownAndAccountChangeClearsState() = runTest {
        val vm = MyObjectsViewModel(repository)
        vm.account("user")
        advanceUntilIdle()
        assertTrue(vm.state.value.loaded)
        coEvery { repository.events() } throws MyObjectsFailure(403)
        vm.load()
        advanceUntilIdle()
        assertNotNull(vm.state.value.error)
        vm.account(null)
        assertFalse(vm.state.value.loaded)
        assertNull(vm.state.value.error)
    }

    @Test fun unauthorizedRequiresSignIn() = runTest {
        coEvery { repository.events() } throws MyObjectsFailure(401)
        val vm = MyObjectsViewModel(repository)
        vm.account("user")
        advanceUntilIdle()
        assertTrue(vm.state.value.signInRequired)
        assertFalse(vm.state.value.loading)
    }
}
