package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class RingSharingTest {
    private val owner="a1000000-0000-0000-0000-000000000001"
    private val id="b2000000-0000-0000-0000-000000003001"
    @Test fun founderCodeAccepted() { assertEquals("1",RingInvites.normalize("1")) }
    @Test fun surroundingSpaceAccepted() { assertEquals("1",RingInvites.normalize(" 1 ")) }
    @Test fun otherShortCodesRejected() { assertNull(RingInvites.normalize("2"));assertNull(RingInvites.normalize("01")) }
    @Test fun uuidAccepted() { assertEquals(owner,RingInvites.normalize(owner)) }
    @Test fun uuidNormalized() { assertEquals(owner,RingInvites.normalize(owner.uppercase())) }
    @Test fun abbreviatedUuidRejected() { assertNull(RingInvites.normalize("1-1-1-1-1")) }
    @Test fun arbitraryTextRejected() { assertNull(RingInvites.normalize("hello"));assertNull(RingInvites.normalize("")) }
    @Test fun aliasRequiresServerValue() { assertEquals(owner,RingInvites.display(owner,null)) }
    @Test fun aliasDisplayedOnlyWhenReserved() { assertEquals("1",RingInvites.display(owner,"1"));assertEquals(owner,RingInvites.display(owner,"2")) }
    @Test fun legacyEndpointRetained() { assertEquals("ring_request",RingInvites.endpoint(owner)) }
    @Test fun aliasEndpointSeparate() { assertEquals("ring_request_code",RingInvites.endpoint("1")) }
    @Test fun jpegPathFixedToOwner() { assertEquals("$owner/$id.jpg",RingMediaRules.path(owner,id,"image/jpeg")) }
    @Test fun mp4PathFixedToOwner() { assertEquals("$owner/$id.mp4",RingMediaRules.path(owner,id,"video/mp4")) }
    @Test(expected=IllegalArgumentException::class) fun unsupportedUploadMimeRejected() { RingMediaRules.path(owner,id,"text/html") }
    @Test(expected=IllegalArgumentException::class) fun traversalRejected() { RingMediaRules.path("../$owner",id,"image/jpeg") }
    @Test(expected=IllegalArgumentException::class) fun aliasNotStorageOwner() { RingMediaRules.path("1",id,"image/jpeg") }
    @Test fun sizeBounded() { assertTrue(RingMediaRules.validSize(1));assertTrue(RingMediaRules.validSize(6291456));assertFalse(RingMediaRules.validSize(6291457));assertFalse(RingMediaRules.validSize(0));assertFalse(RingMediaRules.validSize(-1)) }
    @Test fun onlyLinkedProfileImagesOffered() {
        val state=PersonalState(DriverProfile(avatar="content://photo",banner=""))
        val choices=RingMediaRules.choices(RingPublications.profile(state.profile),state,emptyList())
        assertEquals(listOf("content://photo"),choices.map { it.uri })
    }
    @Test fun unsupportedVideosNotOffered() {
        val car=GarageCar("car",memories=listOf(TripMemory("content://avi","video/avi","movie"),TripMemory("content://mp4","video/mp4","clip")))
        val choices=RingMediaRules.choices(RingPublications.car(car),PersonalState(cars=listOf(car)),emptyList())
        assertEquals(listOf("content://mp4"),choices.map { it.uri })
    }
    @Test fun linkedMediaNeverCrossesItems() {
        val a=GarageCar("a",cover="content://a");val b=GarageCar("b",cover="content://b")
        assertEquals(listOf("content://a"),RingMediaRules.choices(RingPublications.car(a),PersonalState(cars=listOf(a,b)),emptyList()).map { it.uri })
    }
    @Test fun remoteUrisNotOffered() {
        val car=GarageCar("car",cover="https://example.invalid/photo.jpg")
        assertTrue(RingMediaRules.choices(RingPublications.car(car),PersonalState(cars=listOf(car)),emptyList()).isEmpty())
    }
    @Test fun duplicateUrisOfferedOnce() {
        val car=GarageCar("car",cover="content://same",memories=listOf(TripMemory("content://same","image/jpeg","private-name")))
        val choices=RingMediaRules.choices(RingPublications.car(car),PersonalState(cars=listOf(car)),emptyList())
        assertEquals(1,choices.size);assertFalse(choices.first().label.contains("private-name"))
    }
}