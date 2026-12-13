package com.prxshetty.plume.ask

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldImagesTest {
    private val registry = FieldImageRegistry()

    @Test fun picturesComeBackInTheOrderTheyWereInserted() {
        val one = File("one"); val two = File("two")
        registry.register(one); registry.register(two)
        assertEquals(listOf(one, two), registry.first(2))
    }

    @Test fun onlyAsManyAsTheFieldHoldsAreTaken() {
        registry.register(File("one")); registry.register(File("two"))
        assertEquals(listOf(File("one")), registry.first(1))
        assertEquals(emptyList<File>(), registry.first(0))
    }

    @Test fun theSamePictureInsertedTwiceIsRegisteredTwice() {
        val file = File("same")
        registry.register(file); registry.register(file)
        assertEquals(listOf(file, file), registry.first(2))
    }

    @Test fun aNewFieldClearsTheRegistry() {
        registry.register(File("one"))
        registry.clear()
        assertTrue(registry.first(1).isEmpty())
    }

    @Test fun registrationIsBounded() {
        repeat(20) { registry.register(File("f$it")) }
        assertEquals(8, registry.first(20).size)
    }
}
