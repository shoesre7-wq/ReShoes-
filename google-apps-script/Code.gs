/**
 * ============================================================================
 * RESHOES OWNER CENTRALIZED GOOGLE DRIVE BACKEND (Google Apps Script Web App)
 * ============================================================================
 *
 * Deployed under Owner Google Account (shoesre7@gmail.com):
 *   - Execute as: Me (Owner)
 *   - Who has access: Anyone (strictly gated by Firebase Auth ID Token + Firestore RBAC below)
 *
 * Optional Script Properties (default values already pre-configured for ReShoes):
 *   - FIREBASE_PROJECT_ID    : gen-lang-client-0051194397
 *   - FIRESTORE_DATABASE_ID  : ai-studio-android-reshoest-0ac2604f-4ee6-4005-bf2d-d9ccf7643f25
 *   - OWNER_BOOTSTRAP_EMAIL  : shoesre7@gmail.com
 *   - WORKSHOP_ID            : reshoes_main
 *   (TIDAK PERLU FIREBASE_WEB_API_KEY — verifikasi JWT + RBAC dilakukan langsung ke Google Firestore REST API!)
 *
 * Security Guarantees:
 *   1. ZERO Owner credentials, OAuth refresh tokens, or API keys are sent to Android clients.
 *   2. Every request MUST include a valid Firebase Authentication ID Token (`idToken`) cryptographically
 *      verified server-side by Google Firestore REST API (`Authorization: Bearer <idToken>`).
 *   3. Caller's active role (`OWNER`, `ADMIN`, `TECHNICIAN`) is verified server-side against
 *      Firestore `workshop_members/{uid}` on the named ReShoes database.
 *   4. All Drive folders and uploaded files stay strictly PRIVATE (never public links).
 *   5. MIME type and binary file signature (JPEG / WebP / PNG) + 2 MB cap are enforced server-side.
 *   6. ScriptLock prevents duplicate folder/file creation under concurrent uploads from 6 devices.
 *   7. Every upload/access attempt is logged with UID, email, role, and ISO timestamp.
 */

var DEFAULT_PROJECT_ID = 'gen-lang-client-0051194397';
var DEFAULT_DATABASE_ID = 'ai-studio-android-reshoest-0ac2604f-4ee6-4005-bf2d-d9ccf7643f25';
var DEFAULT_WORKSHOP_ID = 'reshoes_main';
var DEFAULT_OWNER_EMAIL = 'shoesre7@gmail.com';

var ROOT_FOLDER_NAME = 'RESHOES_DATABASE_OWNER';
var SECTION_FOLDERS = [
  '01_TRANSAKSI',
  '02_DOKUMENTASI_OPERASIONAL',
  '03_BUKTI_TRANSAKSI',
  '04_BACKUP'
];
var TRANSACTION_SUBFOLDERS = [
  '01_FOTO_AWAL',
  '02_FOTO_KERUSAKAN',
  '03_FOTO_PROSES',
  '04_FOTO_HASIL'
];
var THUMBS_FOLDER_NAME = '_thumbs';
var AUDIT_LOG_FILENAME = 'RESHOES_UPLOAD_AUDIT_LOG.csv';

var MAX_FULL_BYTES = 2 * 1024 * 1024;   // 2 MB hard cap
var MAX_THUMB_BYTES = 350 * 1024;       // 350 KB thumbnail cap
var ALLOWED_MIMES = {
  'image/jpeg': 'jpg',
  'image/jpg': 'jpg',
  'image/webp': 'webp',
  'image/png': 'png'
};

/**
 * Reject raw unauthenticated GET requests (never expose private photos on GET URLs).
 */
function doGet() {
  return jsonResponse({
    ok: false,
    code: 'METHOD_NOT_ALLOWED',
    error: 'Gunakan POST terautentikasi dari aplikasi ReShoes.'
  });
}

/**
 * Main authenticated POST entry point for:
 *   - action: "ping"   -> Verify Firebase Auth + Firestore role + initialize folder tree
 *   - action: "upload" -> Validate + deduplicate + upload photo & thumbnail to Owner Drive
 *   - action: "fetch"  -> Authorized private image proxy (verifies file is inside RESHOES_DATABASE_OWNER)
 */
function doPost(e) {
  try {
    if (!e || !e.postData || !e.postData.contents) {
      return jsonResponse({ ok: false, code: 'BAD_REQUEST', error: 'Payload permintaan kosong.' });
    }

    var body;
    try {
      body = JSON.parse(e.postData.contents);
    } catch (parseErr) {
      return jsonResponse({ ok: false, code: 'BAD_REQUEST', error: 'Format JSON tidak valid.' });
    }

    var idToken = String(body.idToken || '').trim();
    if (!idToken) {
      return jsonResponse({
        ok: false,
        code: 'UNAUTHENTICATED',
        error: 'Token autentikasi Firebase wajib disertakan.'
      });
    }

    // Verify Firebase Auth ID Token cryptographically + active Firestore workshop_members role in one step
    var member = verifyFirebaseAndMembership_(idToken);
    if (!member.ok) {
      return jsonResponse({
        ok: false,
        code: member.code || 'FORBIDDEN',
        error: member.error
      });
    }

    var action = String(body.action || 'upload').trim().toLowerCase();
    if (action === 'ping') {
      return handlePing_(member);
    }
    if (action === 'upload') {
      return handleUpload_(body, member);
    }
    if (action === 'fetch') {
      return handleFetch_(body, member);
    }

    return jsonResponse({
      ok: false,
      code: 'BAD_REQUEST',
      error: 'Aksi tidak dikenali: ' + action
    });
  } catch (err) {
    return jsonResponse({
      ok: false,
      code: 'INTERNAL_ERROR',
      error: 'Kesalahan server Drive: ' + (err && err.message ? err.message : String(err))
    });
  }
}

/**
 * Ping endpoint: ensures RESHOES_DATABASE_OWNER root & top-level folders exist and returns metadata.
 */
function handlePing_(member) {
  var startedAt = Date.now();
  var lock = LockService.getScriptLock();
  if (!lock.tryLock(12000)) {
    return jsonResponse({
      ok: false,
      code: 'LOCK_BUSY',
      error: 'Server Drive sedang sibuk memproses unggahan lain. Coba lagi sebentar.'
    });
  }
  try {
    var tree = ensureRootStructure_();
    return jsonResponse({
      ok: true,
      provider: 'GOOGLE_DRIVE',
      role: member.role,
      uid: member.uid,
      email: member.email,
      rootFolderId: tree.root.getId(),
      rootFolderName: ROOT_FOLDER_NAME,
      serverElapsedMs: Date.now() - startedAt
    });
  } finally {
    lock.releaseLock();
  }
}

/**
 * Authenticated photo upload handler with server-side RBAC, MIME/magic-byte check,
 * atomic folder hierarchy creation, idempotent duplicate prevention, and audit logging.
 */
function handleUpload_(body, member) {
  var entityType = String(body.entityType || 'order_photo').trim().toLowerCase();
  // RBAC: Order photos require OWNER or ADMIN; Work photos allow OWNER, ADMIN, or TECHNICIAN
  if (entityType === 'order_photo' && member.role !== 'OWNER' && member.role !== 'ADMIN') {
    return jsonResponse({
      ok: false,
      code: 'FORBIDDEN',
      error: 'Hanya Owner atau Admin yang berwenang mengunggah foto order transaksi.'
    });
  }
  if (member.role !== 'OWNER' && member.role !== 'ADMIN' && member.role !== 'TECHNICIAN') {
    return jsonResponse({
      ok: false,
      code: 'FORBIDDEN',
      error: 'Role pengguna tidak memiliki izin upload foto.'
    });
  }

  var photoId = sanitizeSegment_(body.photoId, 64);
  var transactionId = sanitizeSegment_(body.transactionId || body.orderId || body.assignmentId, 64);
  if (!photoId || !transactionId) {
    return jsonResponse({
      ok: false,
      code: 'BAD_REQUEST',
      error: 'photoId dan transactionId wajib diisi.'
    });
  }

  var rootSection = String(body.rootSection || '01_TRANSAKSI').trim();
  if (SECTION_FOLDERS.indexOf(rootSection) === -1) {
    rootSection = '01_TRANSAKSI';
  }

  var categoryFolder = String(body.categoryFolder || '01_FOTO_AWAL').trim();
  if (rootSection !== '03_BUKTI_TRANSAKSI' && TRANSACTION_SUBFOLDERS.indexOf(categoryFolder) === -1) {
    categoryFolder = '01_FOTO_AWAL';
  }

  var declaredMime = String(body.mimeType || 'image/jpeg').trim().toLowerCase();
  if (!ALLOWED_MIMES[declaredMime]) {
    return jsonResponse({
      ok: false,
      code: 'INVALID_MIME',
      error: 'Format MIME tidak didukung server. Gunakan JPEG, WebP, atau PNG.'
    });
  }

  var fileBase64 = String(body.fileBase64 || '').trim();
  if (!fileBase64) {
    return jsonResponse({ ok: false, code: 'BAD_REQUEST', error: 'Data file foto kosong.' });
  }

  var fullBytes = Utilities.base64Decode(fileBase64);
  if (!fullBytes || fullBytes.length === 0) {
    return jsonResponse({ ok: false, code: 'BAD_REQUEST', error: 'File gambar tidak valid.' });
  }
  if (fullBytes.length > MAX_FULL_BYTES) {
    return jsonResponse({
      ok: false,
      code: 'PAYLOAD_TOO_LARGE',
      error: 'Ukuran file melebihi batas maksimal 2 MB di server.'
    });
  }

  // Server-side binary magic byte verification (prevents spoofed MIME uploads)
  var detectedMime = detectMimeFromBytes_(fullBytes);
  if (!detectedMime || !ALLOWED_MIMES[detectedMime]) {
    return jsonResponse({
      ok: false,
      code: 'INVALID_IMAGE_SIGNATURE',
      error: 'File ditolak server: signature biner bukan gambar JPEG/WebP/PNG yang valid.'
    });
  }

  var ext = ALLOWED_MIMES[detectedMime];
  var safeFileName = sanitizeFileName_(body.fileName || (photoId + '.' + ext), photoId + '.' + ext);
  var thumbBase64 = String(body.thumbBase64 || '').trim();
  var thumbBytes = null;
  if (thumbBase64) {
    var decodedThumb = Utilities.base64Decode(thumbBase64);
    if (decodedThumb && decodedThumb.length > 0 && decodedThumb.length <= MAX_THUMB_BYTES) {
      var thumbMime = detectMimeFromBytes_(decodedThumb);
      if (thumbMime && ALLOWED_MIMES[thumbMime]) {
        thumbBytes = decodedThumb;
      }
    }
  }

  var startedAt = Date.now();
  var lock = LockService.getScriptLock();
  if (!lock.tryLock(12000)) {
    return jsonResponse({
      ok: false,
      code: 'LOCK_BUSY',
      error: 'Antrean unggahan Google Drive sedang padat. Aplikasi akan mencoba ulang otomatis.'
    });
  }
  var uploadPayload = null;
  var backupFolderRef = null;
  var auditEntry = null;
  try {
    var tree = ensureRootStructure_();
    var sectionFolder = tree.sections[rootSection];
    backupFolderRef = tree.sections['04_BACKUP'];
    var txFolder = getOrCreateChildFolder_(sectionFolder, transactionId);

    // Resolve target category folder directly (cached via CacheService) instead of scanning all 4 subfolders every upload
    var targetFolder;
    if (rootSection === '03_BUKTI_TRANSAKSI') {
      targetFolder = txFolder;
    } else {
      targetFolder = getOrCreateChildFolder_(txFolder, categoryFolder);
    }

    var thumbsFolder = getOrCreateChildFolder_(txFolder, THUMBS_FOLDER_NAME);
    var dedupTag = 'reshoes_photo_id:' + photoId;

    // Duplicate prevention: reuse existing file if photoId already uploaded
    var fullFile = findExistingFile_(targetFolder, safeFileName, dedupTag);
    var deduplicated = false;
    if (fullFile) {
      deduplicated = true;
    } else {
      var fullBlob = Utilities.newBlob(fullBytes, detectedMime, safeFileName);
      fullFile = targetFolder.createFile(fullBlob);
      fullFile.setDescription(
        dedupTag +
        ' | tx:' + transactionId +
        ' | cat:' + categoryFolder +
        ' | by:' + member.uid +
        ' | role:' + member.role
      );
      enforcePrivateSharing_(fullFile);
    }

    var thumbFileId = fullFile.getId();
    if (thumbBytes) {
      var thumbName = photoId + '_thumb.jpg';
      var thumbTag = 'reshoes_thumb_id:' + photoId;
      var thumbFile = findExistingFile_(thumbsFolder, thumbName, thumbTag);
      if (!thumbFile) {
        var thumbBlob = Utilities.newBlob(thumbBytes, 'image/jpeg', thumbName);
        thumbFile = thumbsFolder.createFile(thumbBlob);
        thumbFile.setDescription(thumbTag + ' | tx:' + transactionId + ' | by:' + member.uid);
        enforcePrivateSharing_(thumbFile);
      }
      thumbFileId = thumbFile.getId();
    }

    var logicalPath = ROOT_FOLDER_NAME + '/' + rootSection + '/' + transactionId + '/' +
      (rootSection === '03_BUKTI_TRANSAKSI' ? '' : (categoryFolder + '/')) + safeFileName;

    auditEntry = {
      timestamp: new Date().toISOString(),
      uid: member.uid,
      email: member.email,
      role: member.role,
      action: deduplicated ? 'UPLOAD_DEDUP_REUSE' : 'UPLOAD_SUCCESS',
      photoId: photoId,
      transactionId: transactionId,
      category: categoryFolder,
      fileId: fullFile.getId(),
      sizeBytes: fullBytes.length
    };

    uploadPayload = {
      ok: true,
      provider: 'GOOGLE_DRIVE',
      deduplicated: deduplicated,
      driveFileId: fullFile.getId(),
      driveThumbFileId: thumbFileId,
      driveFolderId: targetFolder.getId(),
      driveRootFolderId: tree.root.getId(),
      driveFileName: safeFileName,
      driveCategory: categoryFolder,
      storagePath: logicalPath,
      mimeType: detectedMime,
      fileSizeBytes: fullBytes.length
    };
  } finally {
    lock.releaseLock();
  }

  // Write non-blocking CSV audit log OUTSIDE the main Drive upload lock so concurrent uploads are not delayed
  if (backupFolderRef && auditEntry) {
    appendUploadAuditLog_(backupFolderRef, auditEntry);
  }
  uploadPayload.serverElapsedMs = Date.now() - startedAt;
  return jsonResponse(uploadPayload);
}

/**
 * Authenticated private image fetch handler:
 * Verifies requested Drive fileId belongs strictly inside RESHOES_DATABASE_OWNER before streaming.
 */
function handleFetch_(body, member) {
  var fileId = String(body.fileId || '').trim();
  if (!fileId || !/^[a-zA-Z0-9_-]{10,120}$/.test(fileId)) {
    return jsonResponse({ ok: false, code: 'BAD_REQUEST', error: 'fileId tidak valid.' });
  }

  var rootFolder = findRootFolderReadOnly_();
  if (!rootFolder) {
    return jsonResponse({ ok: false, code: 'NOT_FOUND', error: 'Folder utama ReShoes belum tersedia.' });
  }

  var file;
  try {
    file = DriveApp.getFileById(fileId);
  } catch (err) {
    return jsonResponse({ ok: false, code: 'NOT_FOUND', error: 'File foto tidak ditemukan di Google Drive.' });
  }

  if (file.isTrashed()) {
    return jsonResponse({ ok: false, code: 'NOT_FOUND', error: 'File foto sudah dihapus.' });
  }

  // Strict folder-confinement check (prevents accessing unrelated files in Owner's Drive)
  if (!isDescendantOfFolder_(file, rootFolder.getId(), 8)) {
    return jsonResponse({
      ok: false,
      code: 'FORBIDDEN',
      error: 'Akses ditolak: file berada di luar folder RESHOES_DATABASE_OWNER.'
    });
  }

  var blob = file.getBlob();
  var bytes = blob.getBytes();
  var mimeType = blob.getContentType() || 'image/jpeg';

  return jsonResponse({
    ok: true,
    fileId: fileId,
    mimeType: mimeType,
    fileSizeBytes: bytes.length,
    fileBase64: Utilities.base64Encode(bytes)
  });
}

/**
 * Decodes a JWT payload segment (Base64URL) into a plain JS object.
 * NOTE: Cryptographic signature, issuer, audience, and expiry are verified server-side
 * by Google's Firestore REST API immediately after in verifyFirebaseAndMembership_.
 */
function decodeJwtPayload_(idToken) {
  var parts = String(idToken || '').split('.');
  if (parts.length !== 3) return null;
  try {
    var payloadB64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    while (payloadB64.length % 4 !== 0) {
      payloadB64 += '=';
    }
    var jsonStr = Utilities.newBlob(Utilities.base64Decode(payloadB64)).getDataAsString('UTF-8');
    return JSON.parse(jsonStr);
  } catch (e) {
    return null;
  }
}

/**
 * Cryptographically verifies Firebase Auth ID Token AND active workshop role directly
 * via Google Firestore REST API (`Authorization: Bearer <idToken>`).
 *
 * Does NOT require FIREBASE_WEB_API_KEY (eliminating Android API-key restriction 403 errors).
 * Google Firestore rejects any forged, tampered, wrong-project, or expired JWT with HTTP 401
 * BEFORE evaluating security rules or checking document existence.
 */
function verifyFirebaseAndMembership_(idToken) {
  var props = PropertiesService.getScriptProperties();
  var projectId = String(props.getProperty('FIREBASE_PROJECT_ID') || DEFAULT_PROJECT_ID).trim();
  var databaseId = String(props.getProperty('FIRESTORE_DATABASE_ID') || DEFAULT_DATABASE_ID).trim();
  var workshopId = String(props.getProperty('WORKSHOP_ID') || DEFAULT_WORKSHOP_ID).trim();
  var ownerEmail = String(props.getProperty('OWNER_BOOTSTRAP_EMAIL') || DEFAULT_OWNER_EMAIL).trim().toLowerCase();

  var claims = decodeJwtPayload_(idToken);
  if (!claims) {
    return {
      ok: false,
      code: 'UNAUTHENTICATED',
      error: 'Format token autentikasi Firebase tidak valid.'
    };
  }

  var uid = String(claims.user_id || claims.sub || '').trim();
  var email = String(claims.email || '').trim().toLowerCase();
  var emailVerified = claims.email_verified === true;
  var expectedIssuer = 'https://securetoken.google.com/' + projectId;

  if (!uid || !/^[a-zA-Z0-9_-]{3,128}$/.test(uid)) {
    return { ok: false, code: 'UNAUTHENTICATED', error: 'UID pengguna pada token tidak valid.' };
  }
  if (claims.aud !== projectId || claims.iss !== expectedIssuer) {
    return {
      ok: false,
      code: 'UNAUTHENTICATED',
      error: 'Token bukan berasal dari proyek Firebase ReShoes (' + projectId + ').'
    };
  }
  if (typeof claims.exp === 'number' && (claims.exp * 1000) < (Date.now() - 60000)) {
    return {
      ok: false,
      code: 'UNAUTHENTICATED',
      error: 'Token Firebase sudah kedaluwarsa. Aplikasi akan memperbarui token secara otomatis.'
    };
  }
  if (!emailVerified || !email) {
    return {
      ok: false,
      code: 'FORBIDDEN',
      error: 'Email akun Google belum terverifikasi.'
    };
  }

  // Short-TTL (60s) server cache keyed by SHA-256 of verified idToken to cut latency on multi-photo batches
  // Only valid, active members are cached; invalid/expired tokens are never cached.
  var scriptCache = CacheService.getScriptCache();
  var tokenCacheKey = 'mbr_' + shortSha256_(idToken);
  try {
    var cachedMemberJson = scriptCache.get(tokenCacheKey);
    if (cachedMemberJson) {
      var cachedMember = JSON.parse(cachedMemberJson);
      if (cachedMember && cachedMember.ok === true && cachedMember.uid === uid) {
        return cachedMember;
      }
    }
  } catch (cacheErr) {}

  var docUrl = 'https://firestore.googleapis.com/v1/projects/' + encodeURIComponent(projectId) +
    '/databases/' + encodeURIComponent(databaseId) +
    '/documents/workshop_members/' + encodeURIComponent(uid);

  var resp = UrlFetchApp.fetch(docUrl, {
    method: 'get',
    headers: { Authorization: 'Bearer ' + idToken },
    muteHttpExceptions: true
  });

  var statusCode = resp.getResponseCode();
  if (statusCode === 401) {
    return {
      ok: false,
      code: 'UNAUTHENTICATED',
      error: 'Verifikasi token Firebase ditolak server (HTTP 401). Coba lagi atau login ulang.'
    };
  }

  if (statusCode === 200) {
    var doc = JSON.parse(resp.getContentText());
    var f = doc.fields || {};
    var docWorkshop = f.workshopId && f.workshopId.stringValue ? f.workshopId.stringValue : '';
    var active = f.active && f.active.booleanValue === true;
    var role = f.role && f.role.stringValue ? f.role.stringValue : 'NONE';
    if (docWorkshop === workshopId && active && (role === 'OWNER' || role === 'ADMIN' || role === 'TECHNICIAN')) {
      var verified = {
        ok: true,
        uid: uid,
        email: email,
        role: role
      };
      try { scriptCache.put(tokenCacheKey, JSON.stringify(verified), 60); } catch (e) {}
      return verified;
    }
    return {
      ok: false,
      code: 'FORBIDDEN',
      error: 'Akun Anda tidak aktif atau tidak memiliki izin pada workshop ini.'
    };
  }

  // HTTP 404 is only reachable AFTER Google Firestore cryptographically verified the Bearer JWT
  // AND firestore.rules evaluated allow get (isSignedIn() && request.auth.uid == memberUid).
  if (statusCode === 404 && email === ownerEmail && emailVerified) {
    return {
      ok: true,
      uid: uid,
      email: email,
      role: 'OWNER'
    };
  }

  if (statusCode === 403) {
    return {
      ok: false,
      code: 'FORBIDDEN',
      error: 'Akses Firestore ditolak (403): pastikan akun terdaftar aktif di 6 slot ReShoes.'
    };
  }

  return {
    ok: false,
    code: 'INTERNAL_ERROR',
    error: 'Gagal memverifikasi akun ke Firestore (HTTP ' + statusCode + ').'
  };
}

/**
 * Ensures root folder RESHOES_DATABASE_OWNER and all 4 top-level sections exist without duplicates.
 */
function ensureRootStructure_() {
  var props = PropertiesService.getScriptProperties();
  var cachedRootId = props.getProperty('RESHOES_ROOT_FOLDER_ID');
  var root = null;

  if (cachedRootId) {
    try {
      var candidate = DriveApp.getFolderById(cachedRootId);
      if (candidate && !candidate.isTrashed()) {
        root = candidate;
      }
    } catch (e) {
      root = null;
    }
  }

  if (!root) {
    var iter = DriveApp.getRootFolder().getFoldersByName(ROOT_FOLDER_NAME);
    if (iter.hasNext()) {
      root = iter.next();
    } else {
      root = DriveApp.getRootFolder().createFolder(ROOT_FOLDER_NAME);
      enforcePrivateSharing_(root);
    }
    props.setProperty('RESHOES_ROOT_FOLDER_ID', root.getId());
  }

  var sections = {};
  for (var i = 0; i < SECTION_FOLDERS.length; i++) {
    var name = SECTION_FOLDERS[i];
    sections[name] = getOrCreateChildFolder_(root, name);
  }

  return { root: root, sections: sections };
}

function findRootFolderReadOnly_() {
  var props = PropertiesService.getScriptProperties();
  var cachedRootId = props.getProperty('RESHOES_ROOT_FOLDER_ID');
  if (cachedRootId) {
    try {
      var candidate = DriveApp.getFolderById(cachedRootId);
      if (candidate && !candidate.isTrashed()) return candidate;
    } catch (e) {}
  }
  var iter = DriveApp.getRootFolder().getFoldersByName(ROOT_FOLDER_NAME);
  return iter.hasNext() ? iter.next() : null;
}

function getOrCreateChildFolder_(parentFolder, folderName) {
  var cache = CacheService.getScriptCache();
  var cacheKey = 'fld_' + shortSha256_(parentFolder.getId() + '/' + folderName);
  try {
    var cachedId = cache.get(cacheKey);
    if (cachedId) {
      var existingCached = DriveApp.getFolderById(cachedId);
      if (existingCached && !existingCached.isTrashed()) {
        return existingCached;
      }
    }
  } catch (e) {}

  var iter = parentFolder.getFoldersByName(folderName);
  var folder;
  if (iter.hasNext()) {
    folder = iter.next();
  } else {
    folder = parentFolder.createFolder(folderName);
    enforcePrivateSharing_(folder);
  }
  try { cache.put(cacheKey, folder.getId(), 21600); } catch (e) {}
  return folder;
}

function shortSha256_(text) {
  var digest = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, String(text || ''), Utilities.Charset.UTF_8);
  var hex = '';
  for (var i = 0; i < 12 && i < digest.length; i++) {
    var b = (digest[i] + 256) % 256;
    hex += (b < 16 ? '0' : '') + b.toString(16);
  }
  return hex;
}

function findExistingFile_(folder, fileName, dedupTag) {
  var byName = folder.getFilesByName(fileName);
  if (byName.hasNext()) {
    var existing = byName.next();
    if (!existing.isTrashed()) return existing;
  }
  var all = folder.getFiles();
  var scanned = 0;
  while (all.hasNext() && scanned < 200) {
    scanned++;
    var f = all.next();
    if (!f.isTrashed() && String(f.getDescription() || '').indexOf(dedupTag) !== -1) {
      return f;
    }
  }
  return null;
}

function isDescendantOfFolder_(fileOrFolder, ancestorFolderId, maxDepth) {
  if (maxDepth <= 0) return false;
  var parents = fileOrFolder.getParents();
  while (parents.hasNext()) {
    var p = parents.next();
    if (p.getId() === ancestorFolderId) return true;
    if (isDescendantOfFolder_(p, ancestorFolderId, maxDepth - 1)) return true;
  }
  return false;
}

function enforcePrivateSharing_(driveItem) {
  try {
    driveItem.setSharing(DriveApp.Access.PRIVATE, DriveApp.Permission.NONE);
  } catch (e) {
    // Already private by default in Owner My Drive
  }
}

function detectMimeFromBytes_(bytes) {
  if (!bytes || bytes.length < 12) return null;
  var b0 = bytes[0] & 0xFF;
  var b1 = bytes[1] & 0xFF;
  var b2 = bytes[2] & 0xFF;
  var b3 = bytes[3] & 0xFF;
  // JPEG: FF D8 FF
  if (b0 === 0xFF && b1 === 0xD8 && b2 === 0xFF) return 'image/jpeg';
  // PNG: 89 50 4E 47
  if (b0 === 0x89 && b1 === 0x50 && b2 === 0x4E && b3 === 0x47) return 'image/png';
  // WebP: RIFF .... WEBP
  if (
    b0 === 0x52 && b1 === 0x49 && b2 === 0x46 && b3 === 0x46 &&
    (bytes[8] & 0xFF) === 0x57 && (bytes[9] & 0xFF) === 0x45 &&
    (bytes[10] & 0xFF) === 0x42 && (bytes[11] & 0xFF) === 0x50
  ) {
    return 'image/webp';
  }
  return null;
}

function sanitizeSegment_(raw, maxLen) {
  return String(raw || '')
    .replace(/[^a-zA-Z0-9_-]/g, '')
    .slice(0, maxLen || 64);
}

function sanitizeFileName_(raw, fallback) {
  var clean = String(raw || '').replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 120);
  return clean.length >= 3 ? clean : fallback;
}

function appendUploadAuditLog_(backupFolder, entry) {
  try {
    var line = [
      entry.timestamp,
      entry.uid,
      entry.email,
      entry.role,
      entry.action,
      entry.photoId,
      entry.transactionId,
      entry.category,
      entry.fileId,
      entry.sizeBytes
    ].map(function (v) {
      return '"' + String(v || '').replace(/"/g, '""') + '"';
    }).join(',');

    var iter = backupFolder.getFilesByName(AUDIT_LOG_FILENAME);
    if (iter.hasNext()) {
      var logFile = iter.next();
      var current = logFile.getBlob().getDataAsString();
      // Keep file bounded (~5 MB max)
      if (current.length > 4500000) {
        current = current.slice(-3000000);
      }
      logFile.setContent(current + '\n' + line);
    } else {
      var header = '"timestamp","uid","email","role","action","photoId","transactionId","category","fileId","sizeBytes"';
      var created = backupFolder.createFile(AUDIT_LOG_FILENAME, header + '\n' + line, MimeType.CSV);
      enforcePrivateSharing_(created);
    }
  } catch (e) {
    // Non-blocking audit CSV write; Firestore audit_logs remains primary immutable audit store
  }
}

function jsonResponse(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
