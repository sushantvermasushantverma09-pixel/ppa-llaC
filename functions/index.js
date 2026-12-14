const { onDocumentCreated, onDocumentUpdated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const logger = require("firebase-functions/logger");
const crypto = require("crypto");
const nodemailer = require("nodemailer");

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

async function dispatchOtpEmail({ toEmail, otp }) {
  const subject = `${otp} is your QuadCall login verification code`;
  const textBody = `Your QuadCall Google login OTP is ${otp}. It expires in 10 minutes. If you did not request this, ignore this email.`;
  const htmlBody = `
    <div style="font-family:Arial,sans-serif;max-width:480px;margin:0 auto;padding:24px;background:#0d1228;color:#dde1ff;border-radius:16px;">
      <h2 style="margin:0 0 12px;color:#4cd7f6;">QuadCall Verification</h2>
      <p style="margin:0 0 16px;color:#c3c6d7;">Enter this 6-digit OTP to finish signing in with Google:</p>
      <div style="font-size:32px;font-weight:700;letter-spacing:8px;padding:14px 20px;background:#191e35;border:1px solid #4cd7f6;border-radius:12px;text-align:center;color:#ffffff;">
        ${otp}
      </div>
      <p style="margin:16px 0 0;font-size:12px;color:#8d90a0;">This code expires in 10 minutes.</p>
    </div>
  `.trim();

  const brevoKey = process.env.BREVO_API_KEY || "";
  const resendKey = process.env.RESEND_API_KEY || "";
  const fromEmail = process.env.OTP_FROM_EMAIL || process.env.SMTP_USER || "";

  if (brevoKey && fromEmail) {
    const resp = await fetch("https://api.brevo.com/v3/smtp/email", {
      method: "POST",
      headers: {
        "api-key": brevoKey,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        sender: { name: "QuadCall", email: fromEmail },
        to: [{ email: toEmail }],
        subject,
        htmlContent: htmlBody,
        textContent: textBody,
      }),
    });
    if (!resp.ok) {
      const errText = await resp.text();
      throw new Error(`Brevo API error ${resp.status}: ${errText}`);
    }
    return;
  }

  if (resendKey && fromEmail) {
    const resp = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${resendKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: `QuadCall <${fromEmail}>`,
        to: [toEmail],
        subject,
        html: htmlBody,
        text: textBody,
      }),
    });
    if (!resp.ok) {
      const errText = await resp.text();
      throw new Error(`Resend API error ${resp.status}: ${errText}`);
    }
    return;
  }

  const smtpUser = process.env.SMTP_USER || "";
  const smtpPass = process.env.SMTP_PASS || "";
  const smtpHost = process.env.SMTP_HOST || "smtp.gmail.com";
  const smtpPort = Number(process.env.SMTP_PORT || 465);

  if (smtpUser && smtpPass) {
    const transporter = nodemailer.createTransport({
      host: smtpHost,
      port: smtpPort,
      secure: smtpPort === 465,
      auth: { user: smtpUser, pass: smtpPass },
    });
    await transporter.sendMail({
      from: `QuadCall <${fromEmail || smtpUser}>`,
      to: toEmail,
      subject,
      text: textBody,
      html: htmlBody,
    });
    return;
  }

  throw new Error(
    "Email provider not configured in Cloud Functions. Set BREVO_API_KEY, RESEND_API_KEY, or SMTP_USER/SMTP_PASS."
  );
}

exports.sendGoogleLoginOtp = onDocumentCreated(
  {
    document: "users/{userId}/otp_challenges/{challengeId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const challenge = snap.data();
    if (!challenge) return;

    if (challenge.deliveryMode !== "CLOUD_FUNCTION" || challenge.status !== "PENDING") {
      return;
    }

    const email = String(challenge.email || "").trim();
    if (!email || !email.includes("@")) {
      await snap.ref.update({
        status: "FAILED",
        errorMessage: "Valid email address missing on Google account.",
        updatedAt: FieldValue.serverTimestamp(),
      });
      return;
    }

    const otp = String(crypto.randomInt(100000, 1000000));
    const otpSalt = crypto.randomBytes(16).toString("hex");
    const otpHash = crypto.createHash("sha256").update(`${otp}:${otpSalt}`).digest("hex");
    const expiresAtMillis = Date.now() + 10 * 60 * 1000;

    try {
      await dispatchOtpEmail({ toEmail: email, otp });
      await snap.ref.update({
        otpHash,
        otpSalt,
        expiresAtMillis,
        status: "SENT",
        updatedAt: FieldValue.serverTimestamp(),
      });
    } catch (err) {
      logger.error("Failed to send Google Login OTP email", { email, err });
      await snap.ref.update({
        status: "FAILED",
        errorMessage: String(err.message || "Failed to send OTP email").slice(0, 290),
        updatedAt: FieldValue.serverTimestamp(),
      });
    }
  }
);

exports.sendChatMessagePush = onDocumentCreated(
  {
    document: "chats/{chatId}/messages/{messageId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const msg = event.data?.data();
    if (!msg) return;

    const senderUid = String(msg.senderUid || "");
    const recipientUid = String(msg.recipientUid || "");
    const text = String(msg.text || "").trim();
    if (!senderUid || !recipientUid || !text || senderUid === recipientUid) return;

    const db = getFirestore(DATABASE_ID);
    const [recipientSnap, senderSnap] = await Promise.all([
      db.collection("users").doc(recipientUid).get(),
      db.collection("users").doc(senderUid).get(),
    ]);

    const fcmToken = recipientSnap.data()?.fcmToken;
    if (!fcmToken || typeof fcmToken !== "string") return;

    const senderName = String(senderSnap.data()?.displayName || "QuadCall Message").slice(0, 60);

    try {
      await getMessaging().send({
        token: fcmToken.trim(),
        android: {
          priority: "high",
          ttl: 60 * 60 * 1000,
        },
        data: {
          type: "chat_message",
          chat_id: String(event.params.chatId || ""),
          message_id: String(event.params.messageId || ""),
          sender_uid: senderUid,
          sender_name: senderName,
          message_text: text.slice(0, 240),
        },
      });
    } catch (err) {
      logger.error("Failed to send chat message push", { recipientUid, err });
      await clearStaleTokenIfInvalid(db, recipientUid, err);
    }
  }
);

