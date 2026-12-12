const { onDocumentCreated, onDocumentUpdated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const logger = require("firebase-functions/logger");

initializeApp();

const DATABASE_ID = "ai-studio-android-quadcall-6fb8565d-13b4-49bc-bd67-9f11bb99e4b1";

function resolveCalleeId(invite) {
  return invite.calleeUid || invite.calleeId || invite.toUserId || invite.receiverId || "";
}

async function clearStaleTokenIfInvalid(db, calleeId, err) {
  const code = err && err.code;
  if (
    code === "messaging/registration-token-not-registered" ||
    code === "messaging/invalid-registration-token"
  ) {
    try {
      await db.collection("users").doc(calleeId).update({
        fcmToken: FieldValue.delete(),
        updatedAt: FieldValue.serverTimestamp(),
      });
    } catch (cleanupErr) {
      logger.warn("Unable to remove stale FCM token", cleanupErr);
    }
  }
}

exports.sendIncomingCallPush = onDocumentCreated(
  {
    document: "call_invites/{inviteId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const invite = event.data?.data();
    if (!invite) return;

    const status = String(invite.status || "").toUpperCase();
    if (status && status !== "RINGING") return;

    const calleeId = resolveCalleeId(invite);
    if (!calleeId) return;

    const db = getFirestore(DATABASE_ID);
    const userSnap = await db.collection("users").doc(calleeId).get();
    const fcmToken = userSnap.data()?.fcmToken;
    if (!fcmToken || typeof fcmToken !== "string") return;

    const rawCallMode = String(invite.callMode || "").toUpperCase();
    const isVideo = Boolean(invite.isVideo ?? invite.is_video ?? (rawCallMode === "VIDEO"));
    const callMode = isVideo ? "VIDEO" : "VOICE";
    const roomCode = String(invite.roomId || invite.roomCode || invite.room_code || "");
    const callerName = String(invite.callerName || invite.caller_name || "QuadCall");
    const roomName = String(invite.roomName || callerName || "QuadCall");

    // High-priority data-only FCM message (band app ko jagane ke liye)
    try {
      await getMessaging().send({
        token: fcmToken.trim(),
        android: {
          priority: "high",
          ttl: 45 * 1000,
        },
        data: {
          type: "incoming_call",
          invite_id: String(event.params.inviteId || ""),
          caller_name: callerName,
          room_code: roomCode,
          room_name: roomName,
          call_mode: callMode,
          is_video: String(isVideo),
        },
      });
    } catch (err) {
      logger.error("Failed to send incoming call push", { calleeId, err });
      await clearStaleTokenIfInvalid(db, calleeId, err);
    }
  }
);

exports.cancelCallPush = onDocumentUpdated(
  {
    document: "call_invites/{inviteId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!after) return;

    const beforeStatus = String(before?.status || "").toLowerCase();
    const afterStatus = String(after.status || "").toLowerCase();
    if (beforeStatus === afterStatus) return;

    if (afterStatus === "cancelled" || afterStatus === "ended") {
      const calleeId = resolveCalleeId(after);
      if (!calleeId) return;

      const db = getFirestore(DATABASE_ID);
      const userSnap = await db.collection("users").doc(calleeId).get();
      const fcmToken = userSnap.data()?.fcmToken;
      if (!fcmToken || typeof fcmToken !== "string") return;

      try {
        await getMessaging().send({
          token: fcmToken.trim(),
          android: {
            priority: "high",
            ttl: 30 * 1000,
          },
          data: {
            type: "cancel_call",
            invite_id: String(event.params.inviteId || ""),
            room_code: String(after.roomId || after.roomCode || after.room_code || ""),
          },
        });
      } catch (err) {
        logger.error("Failed to send cancel call push", { calleeId, err });
        await clearStaleTokenIfInvalid(db, calleeId, err);
      }
    }
  }
);
