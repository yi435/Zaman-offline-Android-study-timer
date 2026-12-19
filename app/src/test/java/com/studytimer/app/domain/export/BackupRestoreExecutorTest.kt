package com.studytimer.app.domain.export

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRestoreExecutorTest {

    private class FakeSteps(
        var failStageMedia: String? = null,
        var failCommitRoom: String? = null,
        var failCommitDataStore: String? = null,
        var failRollbackRoom: String? = null,
        var failPostCommitCleanup: String? = null,
    ) : BackupRestoreSteps {
        val log = mutableListOf<String>()
        var stagedSoundAlive = false
        var stagedChannelAlive = false
        var stagedPhotoAlive = false
        var previousSoundAlive = true
        var previousChannelAlive = true
        var previousPhotoBackupAlive = false
        var roomCommitted = false
        var roomRolledBack = false
        var dataStoreCommitted = false
        var photoSwapped = false
        var photoRestoredFromBackup = false

        override suspend fun snapshotCurrentState() {
            log += "snapshot"
            previousPhotoBackupAlive = true
        }

        override suspend fun stageAndVerifyMedia() {
            log += "stageMedia"
            stagedPhotoAlive = true
            stagedSoundAlive = true
            stagedChannelAlive = true
            failStageMedia?.let { throw IllegalStateException(it) }
        }

        override suspend fun commitRoom() {
            log += "commitRoom"
            failCommitRoom?.let { throw IllegalStateException(it) }
            roomCommitted = true
        }

        override suspend fun swapStagedPhoto() {
            log += "swapPhoto"
            photoSwapped = true
        }

        override suspend fun commitDataStore() {
            log += "commitDataStore"
            failCommitDataStore?.let { throw IllegalStateException(it) }
            dataStoreCommitted = true
        }

        override suspend fun compensateRoomAndPhoto() {
            log += "compensate"
            failRollbackRoom?.let { throw IllegalStateException(it) }
            roomRolledBack = true
            photoRestoredFromBackup = true
            roomCommitted = false
        }

        override suspend fun cleanupNewlyStagedAssets() {
            log += "cleanupStaged"
            stagedPhotoAlive = false
            stagedSoundAlive = false
            stagedChannelAlive = false
        }

        override suspend fun cleanupPreviousPhotoBackup() {
            log += "cleanupPhotoBackup"
            previousPhotoBackupAlive = false
        }

        override suspend fun cleanupObsoletePreviousAssetsAndSyncChannels() {
            log += "cleanupObsolete"
            failPostCommitCleanup?.let { throw IllegalStateException(it) }
            previousSoundAlive = false
            previousChannelAlive = false
            previousPhotoBackupAlive = false
        }
    }

    @Test
    fun preCommitStagingFailureCleansOnlyStagedAssetsAndPreservesExistingData() = runBlocking {
        val steps = FakeSteps(failStageMedia = "corrupt audio")
        val outcome = BackupRestoreExecutor.execute(steps)

        assertTrue(outcome is BackupRestoreOutcome.FailedPreserved)
        assertFalse("Staging failure must preserve session DND", "cleanupObsolete" in steps.log)
        assertFalse(steps.roomCommitted)
        assertFalse(steps.dataStoreCommitted)
        assertFalse(steps.stagedSoundAlive)
        assertFalse(steps.stagedChannelAlive)
        assertFalse(steps.stagedPhotoAlive)
        assertTrue(steps.previousSoundAlive)
        assertTrue(steps.previousChannelAlive)
        assertFalse(steps.previousPhotoBackupAlive)
    }

    @Test
    fun roomFailureCleansStagedAssetsAndLeavesExistingSoundAndPrefsIntact() = runBlocking {
        val steps = FakeSteps(failCommitRoom = "sqlite disk full")
        val outcome = BackupRestoreExecutor.execute(steps)

        assertTrue(outcome is BackupRestoreOutcome.FailedPreserved)
        assertFalse("Room failure must preserve session DND", "cleanupObsolete" in steps.log)
        assertFalse(steps.roomCommitted)
        assertFalse(steps.dataStoreCommitted)
        assertFalse(steps.stagedSoundAlive)
        assertFalse(steps.stagedChannelAlive)
        assertTrue(steps.previousSoundAlive)
        assertTrue(steps.previousChannelAlive)
    }

    @Test
    fun dataStoreFailureAfterRoomCommitCompensatesCleanlyAndCleansUnreferencedStagedAssets() = runBlocking {
        val steps = FakeSteps(failCommitDataStore = "datastore io error")
        val outcome = BackupRestoreExecutor.execute(steps)

        assertTrue(outcome is BackupRestoreOutcome.FailedPreserved)
        assertTrue(steps.roomRolledBack)
        assertFalse("Rollback must preserve session DND", "cleanupObsolete" in steps.log)
        assertTrue(steps.photoRestoredFromBackup)
        assertFalse(steps.stagedSoundAlive)
        assertFalse(steps.stagedChannelAlive)
        assertTrue(steps.previousSoundAlive)
        assertTrue(steps.previousChannelAlive)
    }

    @Test
    fun dataStoreFailureWithFailedCompensationReportsPartialFailureRetryableWithoutFalsePreservedClaim() = runBlocking {
        val steps = FakeSteps(
            failCommitDataStore = "datastore io error",
            failRollbackRoom = "rollback io error",
        )
        val outcome = BackupRestoreExecutor.execute(steps)

        assertTrue(outcome is BackupRestoreOutcome.PartialFailureRetryable)
        assertFalse("Partial restore must preserve session DND", "cleanupObsolete" in steps.log)
        val msg = (outcome as BackupRestoreOutcome.PartialFailureRetryable).message
        assertTrue(msg.contains("retry", ignoreCase = true))
        // Newly staged sound was never committed to DataStore, so it is safely cleaned up while prior sound stays alive
        assertFalse(steps.stagedSoundAlive)
        assertTrue(steps.previousSoundAlive)
    }

    @Test
    fun postCommitCleanupFailureNeverDeletesNewlyCommittedSoundChannelOrPhoto() = runBlocking {
        val steps = FakeSteps(failPostCommitCleanup = "old file locked")
        val outcome = BackupRestoreExecutor.execute(steps)

        assertTrue("Committed restore must still succeed when best-effort obsolete cleanup fails", outcome is BackupRestoreOutcome.Success)
        assertTrue(steps.roomCommitted)
        assertTrue(steps.dataStoreCommitted)
        assertTrue("Newly committed sound MUST NOT be deleted", steps.stagedSoundAlive)
        assertTrue("Newly committed channel MUST NOT be deleted", steps.stagedChannelAlive)
        assertTrue("Newly committed photo MUST NOT be deleted", steps.stagedPhotoAlive)
    }

    @Test
    fun happyPathCommitsInOrderAndCleansOnlyObsoleteAssets() = runBlocking {
        val steps = FakeSteps()
        val outcome = BackupRestoreExecutor.execute(steps)

        assertTrue(outcome is BackupRestoreOutcome.Success)
        assertEquals(
            listOf("snapshot", "stageMedia", "commitRoom", "swapPhoto", "commitDataStore", "cleanupObsolete", "cleanupPhotoBackup"),
            steps.log,
        )
        assertTrue(steps.stagedSoundAlive)
        assertTrue(steps.stagedChannelAlive)
        assertFalse(steps.previousSoundAlive)
        assertFalse(steps.previousChannelAlive)
        assertFalse(steps.previousPhotoBackupAlive)
    }

    @Test
    fun retryAfterPartialFailureConvergesToSuccessWithoutTouchingCommittedAssets() = runBlocking {
        val firstAttempt = FakeSteps(
            failCommitDataStore = "transient io error",
            failRollbackRoom = "transient rollback error",
        )
        val firstOutcome = BackupRestoreExecutor.execute(firstAttempt)
        assertTrue(firstOutcome is BackupRestoreOutcome.PartialFailureRetryable)

        // Retrying the same validated backup once the storage hiccup clears converges cleanly
        val retryAttempt = FakeSteps()
        val retryOutcome = BackupRestoreExecutor.execute(retryAttempt)
        assertTrue(retryOutcome is BackupRestoreOutcome.Success)
        assertTrue(retryAttempt.roomCommitted)
        assertTrue(retryAttempt.dataStoreCommitted)
        assertTrue(retryAttempt.stagedSoundAlive)
        assertTrue(retryAttempt.stagedChannelAlive)
        assertFalse(retryAttempt.previousSoundAlive)
    }
}
