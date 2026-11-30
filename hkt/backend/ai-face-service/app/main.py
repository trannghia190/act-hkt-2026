import os
import sys
import hmac
import json
import time
import hashlib
import base64
import logging
import asyncio
import sqlite3
import urllib.request
from typing import Optional, List, Dict, Any
from datetime import datetime, timezone, timedelta

import cv2
import numpy as np
from fastapi import FastAPI, UploadFile, File, Form, HTTPException, status, Body, Header
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

try:
    import asyncpg  # lưu vector vào PostgreSQL/pgvector (production)
except ImportError:  # pragma: no cover - fallback khi chạy standalone
    asyncpg = None

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(name)s: %(message)s")
logger = logging.getLogger("ai-face-service")

# ====================================================
# FASTAPI APPLICATION
# ====================================================
app = FastAPI(
    title="ACT HR 2026 - AI Face Recognition & Biometric Service",
    description="Microservice nhận diện khuôn mặt Deep Learning (OpenCV YuNet + SFace ONNX 128D & Cosine Search)",
    version="2.1.0",
)

_ai_allowed_origins = [o.strip() for o in os.environ.get(
    "AI_ALLOWED_ORIGINS",
    "http://localhost:5173,http://localhost:3000,http://127.0.0.1:5173",
).split(",") if o.strip()]
app.add_middleware(
    CORSMiddleware,
    allow_origins=_ai_allowed_origins,
    allow_credentials=False,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["Content-Type", "Authorization", "X-Internal-Token"],
)

# ====================================================
# PATHS & CONFIGURATION
# ====================================================
BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODELS_DIR = os.path.join(BASE_DIR, "models")
SQLITE_DB_FILE = os.path.join(BASE_DIR, "saas_faces.db")
DATA_DIR = os.environ.get("DATA_DIR", os.path.join(BASE_DIR, "data"))
os.makedirs(MODELS_DIR, exist_ok=True)
os.makedirs(DATA_DIR, exist_ok=True)
JSON_DB_FILE = os.path.join(DATA_DIR, "face_db.json")

# Haar Cascade fallback
CASCADE_PATH = cv2.data.haarcascades + "haarcascade_frontalface_default.xml"
face_cascade = cv2.CascadeClassifier(CASCADE_PATH)

# PostgreSQL / Environment configuration
DATABASE_URL = os.environ.get(
    "DATABASE_URL",
    "postgresql://postgres:postgres123@localhost:5432/pulse_db",
)
# Token nội bộ cho endpoint kích hoạt khuôn mặt sau khi HR duyệt. Endpoint
# /internal/* bị nginx chặn từ ngoài; giá trị mặc định dùng cho dev local.
INTERNAL_API_TOKEN = os.environ.get("INTERNAL_API_TOKEN", "act-pulse-internal-dev")
# Cùng secret HS512 với Core Service để xác thực chữ ký access token của người
# dùng (trình duyệt gọi trực tiếp /ai-face/api/v1/face/verify-json).
JWT_SECRET = os.environ.get("JWT_SECRET", "").encode("utf-8")


def require_internal_token(token: Optional[str]) -> None:
    """Các endpoint quản trị sinh trắc học chỉ Core Service được gọi."""
    if not token or not hmac.compare_digest(token, INTERNAL_API_TOKEN):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN,
                            detail="Chỉ Core Service được phép truy cập.")
SIMILARITY_THRESHOLD = float(os.environ.get("FACE_SIMILARITY_THRESHOLD", "0.85"))
SFACE_SIMILARITY_THRESHOLD = float(os.environ.get("SFACE_SIMILARITY_THRESHOLD", "0.85"))
# Official SFace cosine similarity decision threshold (cv::FaceRecognizerSF::FR_COSINE default is 0.363)
SFACE_MATCH_COSINE_THRESHOLD = 0.363
LIVENESS_MOTION_THRESHOLD = float(os.environ.get("FACE_LIVENESS_MOTION", "0.25"))
# Phát hiện khẩu trang khi ĐĂNG KÝ: tỉ lệ điểm ảnh "da" tối thiểu ở vùng mũi-miệng-cằm (0..1)
MASK_MIN_SKIN_RATIO = float(os.environ.get("FACE_MASK_MIN_SKIN_RATIO", "0.35"))

_db_pool = None
employee_db: Dict[str, Dict[str, Any]] = {}

YUNET_MODEL_PATH = os.path.join(MODELS_DIR, "face_detection_yunet.onnx")
SFACE_MODEL_PATH = os.path.join(MODELS_DIR, "face_recognition_sface.onnx")


def ensure_models_exist():
    """Auto-downloads YuNet and SFace ONNX models if not present."""
    models = {
        YUNET_MODEL_PATH: "https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx",
        SFACE_MODEL_PATH: "https://github.com/opencv/opencv_zoo/raw/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx",
    }
    for model_path, url in models.items():
        if not os.path.exists(model_path) or os.path.getsize(model_path) < 1000:
            logger.info("Downloading %s ...", os.path.basename(model_path))
            try:
                req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
                with urllib.request.urlopen(req, timeout=30) as resp, open(model_path, "wb") as out_file:
                    out_file.write(resp.read())
                logger.info("Successfully downloaded %s", os.path.basename(model_path))
            except Exception as e:
                logger.warning("Could not download %s from %s: %s", os.path.basename(model_path), url, e)


ensure_models_exist()

# Initialize OpenCV DNN models
try:
    detector = cv2.FaceDetectorYN.create(
        model=YUNET_MODEL_PATH,
        config="",
        input_size=(320, 320),
        score_threshold=0.45,
        nms_threshold=0.3,
        top_k=5000,
    )
    recognizer = cv2.FaceRecognizerSF.create(model=SFACE_MODEL_PATH, config="")
    logger.info("OpenCV YuNet & SFace models initialized successfully.")
except Exception as e:
    logger.error("Failed to initialize OpenCV Face models: %s", e)
    detector = None
    recognizer = None


# ====================================================
# DATABASE & SEEDING (SQLite & PostgreSQL & JSON)
# ====================================================
def init_database():
    """Initializes SQLite tables for persistent face identities without synthetic/random seeds."""
    with sqlite3.connect(SQLITE_DB_FILE) as conn:
        conn.execute("""
            CREATE TABLE IF NOT EXISTS face_identities (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                tenant_id TEXT NOT NULL DEFAULT 'default',
                user_id TEXT NOT NULL,
                full_name TEXT NOT NULL,
                department TEXT NOT NULL DEFAULT 'Khối Kỹ Thuật',
                embedding BLOB NOT NULL,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                UNIQUE(tenant_id, user_id)
            );
        """)
        # Purge legacy synthetic persona vectors for demo accounts. NOTE:
        # `length(embedding)` is BYTES, and a real SFace vector is 128 floats
        # = 512 bytes — so a genuine enrollment matches `length = 512` and was
        # being deleted on every restart. Only impossible byte lengths are
        # purged now.
        conn.execute("DELETE FROM face_identities WHERE tenant_id = 'default' AND user_id IN ('Admin', 'admin', '01HR', '05ACT', '136ACT') AND length(embedding) NOT IN (512)")
        conn.commit()


def _parse_vector(raw: Optional[str]) -> List[float]:
    if not raw:
        return []
    return [float(x) for x in raw.strip().strip("[]").split(",") if x.strip()]


def _vector_literal(vec: List[float]) -> str:
    return "[" + ",".join(f"{v:.6f}" for v in vec) + "]"


def _parse_timestamp(value: Any) -> Optional[datetime]:
    """Core Service gửi ISO-8601 dạng chuỗi — asyncpg yêu cầu datetime thật.

    Chuỗi không kèm offset là LocalDateTime theo giờ nghiệp vụ +7; gắn offset
    tường minh để không phụ thuộc session timezone của PostgreSQL khi cast.
    """
    if value is None or isinstance(value, datetime):
        return value
    if not isinstance(value, str):
        return None
    try:
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None
    return dt if dt.tzinfo else dt.replace(tzinfo=timezone(timedelta(hours=7)))



async def init_db() -> None:
    """Kết nối PostgreSQL/pgvector và nạp danh sách khuôn mặt đã đăng ký."""
    global _db_pool
    if asyncpg is None:
        logger.warning("asyncpg chưa cài — dùng SQLite và file JSON tạm thời")
        seed_default_employees()
        return
    try:
        _db_pool = await asyncpg.create_pool(DATABASE_URL, min_size=1, max_size=5)
        async with _db_pool.acquire() as conn:
            await conn.execute('CREATE EXTENSION IF NOT EXISTS vector')
            await conn.execute('CREATE EXTENSION IF NOT EXISTS "uuid-ossp"')
            await conn.execute(
                """
                CREATE TABLE IF NOT EXISTS face_profiles (
                    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
                    user_id UUID NOT NULL UNIQUE REFERENCES users(id),
                    embedding vector(512) NOT NULL,
                    model_version VARCHAR(30) NOT NULL DEFAULT 'sface-512-v1',
                    status VARCHAR(20) NOT NULL DEFAULT 'active',
                    consent_at TIMESTAMPTZ,
                    enrolled_at TIMESTAMPTZ,
                    enrolled_by UUID,
                    reset_by UUID,
                    reset_reason TEXT,
                    last_verified_at TIMESTAMPTZ,
                    created_at TIMESTAMPTZ DEFAULT NOW(),
                    updated_at TIMESTAMPTZ DEFAULT NOW()
                )
                """
            )
            rows = await conn.fetch(
                """
                SELECT u.employee_code, u.full_name, COALESCE(t.name, '—') AS department,
                       f.embedding::text AS embedding
                FROM face_profiles f
                JOIN users u ON u.id = f.user_id
                LEFT JOIN teams t ON t.id = u.team_id
                WHERE f.status = 'active'
                """
            )
        employee_db.clear()
        for row in rows:
            vec = _parse_vector(row["embedding"])
            # Postgres lưu vector(512): 128 chiều SFace thật + phần đệm 0.
            # Lấy đúng 128 chiều đầu để khớp không gian với truy vấn 128D
            # (không cắt theo giá trị 0 vì phần tử cuối hợp lệ cũng có thể = 0).
            if len(vec) > 128:
                vec = vec[:128]
            employee_db[row["employee_code"]] = {
                "employee_code": row["employee_code"],
                "full_name": row["full_name"],
                "department": row["department"],
                "vector": vec,
            }
        # PostgreSQL là nguồn chuẩn cho hồ sơ đang active — đồng bộ lại SQLite
        # để hồ sơ không bị mất khi SQLite bị dọn/đổi máy.
        with sqlite3.connect(SQLITE_DB_FILE) as conn:
            for code, info in employee_db.items():
                if not info["vector"]:
                    continue
                conn.execute(
                    """
                    INSERT INTO face_identities (tenant_id, user_id, full_name, department, embedding)
                    VALUES ('default', ?, ?, ?, ?)
                    ON CONFLICT(tenant_id, user_id) DO UPDATE SET
                        full_name = excluded.full_name,
                        department = excluded.department,
                        embedding = excluded.embedding,
                        created_at = CURRENT_TIMESTAMP
                    """,
                    (
                        code,
                        info["full_name"],
                        info["department"],
                        np.array(info["vector"], dtype=np.float32).tobytes(),
                    ),
                )
            conn.commit()
        logger.info("Đã nạp %d hồ sơ khuôn mặt từ PostgreSQL", len(employee_db))
    except Exception as exc:
        logger.warning("Không kết nối được PostgreSQL (%s) — dùng SQLite và file JSON", exc)
        seed_default_employees()


async def persist_employee_to_db(employee_code: str, vec: List[float],
                                 consent_at: Optional[str] = None) -> bool:
    """Lưu/cập nhật vector đã được HR duyệt vào face_profiles. Trả về True nếu ghi được."""
    if _db_pool is None:
        return False
    try:
        vec_512 = vec.copy()
        if len(vec_512) < 512:
            vec_512 = vec_512 + [0.0] * (512 - len(vec_512))
        async with _db_pool.acquire() as conn:
            result = await conn.execute(
                """
                INSERT INTO face_profiles (user_id, embedding, status, enrolled_at, consent_at)
                SELECT id, $2::vector, 'active', NOW(), $3::timestamptz
                FROM users WHERE LOWER(employee_code) = LOWER($1)
                ON CONFLICT (user_id) DO UPDATE
                  SET embedding = EXCLUDED.embedding,
                      status = 'active',
                      enrolled_at = NOW(),
                      consent_at = COALESCE(EXCLUDED.consent_at, face_profiles.consent_at),
                      updated_at = NOW()
                """,
                employee_code,
                _vector_literal(vec_512),
                _parse_timestamp(consent_at),
            )
            if result.endswith("0"):
                logger.warning("Không tìm thấy nhân viên %s trong bảng users khi kích hoạt vector",
                               employee_code)
                return False
            # Đồng bộ cờ hiển thị trên hồ sơ/ danh sách nhân sự.
            await conn.execute(
                "UPDATE users SET face_enrolled = TRUE WHERE LOWER(employee_code) = LOWER($1)",
                employee_code,
            )
        return True
    except Exception as e:
        logger.error("Lỗi khi lưu vector vào PostgreSQL: %s", e)
        return False


def _store_identity_local(employee_code: str, full_name: str, department: str,
                          vec_list: List[float]) -> None:
    """Ghi danh tính đã duyệt vào SQLite + bộ nhớ tìm kiếm (Postgres do Core/AI ghi riêng)."""
    emb_bytes = np.asarray(vec_list, dtype=np.float32).tobytes()
    with sqlite3.connect(SQLITE_DB_FILE) as conn:
        conn.execute(
            """
            INSERT INTO face_identities (tenant_id, user_id, full_name, department, embedding)
            VALUES ('default', ?, ?, ?, ?)
            ON CONFLICT(tenant_id, user_id) DO UPDATE SET
                full_name = excluded.full_name,
                department = excluded.department,
                embedding = excluded.embedding,
                created_at = CURRENT_TIMESTAMP
            """,
            (employee_code, full_name, department, emb_bytes),
        )
        conn.commit()
    employee_db[employee_code] = {
        "employee_code": employee_code,
        "full_name": full_name,
        "department": department,
        "vector": vec_list,
        "enrolled_at": datetime.now(timezone.utc).isoformat(),
    }


def seed_default_employees():
    """Nạp từ file JSON nếu có."""
    global employee_db
    if os.path.exists(JSON_DB_FILE):
        try:
            with open(JSON_DB_FILE, "r", encoding="utf-8") as f:
                loaded = json.load(f)
                employee_db = {}
                for k, v in loaded.items():
                    if "vector" in v and len(v["vector"]) >= 128:
                        v["vector"] = v["vector"][:128]
                    employee_db[k] = v
                logger.info("Loaded %d employees from %s", len(employee_db), JSON_DB_FILE)
        except Exception as e:
            logger.warning("Could not read db file: %s", e)
    else:
        employee_db = {}


def save_db():
    try:
        with open(JSON_DB_FILE, "w", encoding="utf-8") as f:
            json.dump(employee_db, f, ensure_ascii=False, indent=2)
    except Exception as e:
        logger.error("Failed to save face database: %s", e)


@app.on_event("startup")
async def on_startup() -> None:
    init_database()
    await init_db()


# ====================================================
# PYDANTIC SCHEMAS
# ====================================================
class EmployeeFaceProfile(BaseModel):
    employee_code: str
    full_name: str
    department: str
    confidence_score: float = 0.95
    is_liveness_verified: bool = True


class VerifyResponse(BaseModel):
    is_matched: bool
    matched_employee: Optional[EmployeeFaceProfile] = None
    similarity_score: float = 0.0
    quality_passed: bool = True
    is_liveness_verified: bool = False
    is_proxy_punch_detected: bool = Field(False, description="Explicitly indicates whether proxy punch is detected")
    error_code: Optional[str] = None
    message: str


class EnrollResponse(BaseModel):
    status: str
    employee_code: str
    full_name: str
    message: str
    vector_dimensions: int
    embedding: Optional[List[float]] = None


class VerifyJsonRequest(BaseModel):
    image: str = Field(..., description="Captured face image (data URL or Base64)")
    expected_employee_code: Optional[str] = Field(None, description="Expected employee code for 1:1 check")
    liveness_frames: Optional[List[str]] = Field(None, description="Consecutive frames for liveness detection")
    similarity_threshold: Optional[float] = Field(None, description="Dynamic similarity threshold from rules (e.g. 0.85)")


def _b64url_decode(part: str) -> bytes:
    rem = len(part) % 4
    if rem > 0:
        part += "=" * (4 - rem)
    return base64.urlsafe_b64decode(part.encode("utf-8"))


def verify_access_token(token: str) -> Optional[dict]:
    """Xác thực chữ ký HS512 + hạn dùng của access token do Core Service phát hành.

    Trước đây service chỉ base64-decode payload mà KHÔNG kiểm tra chữ ký, nên ai
    cũng có thể tự tạo token với role=ADMIN. Hàm này thay thế hoàn toàn việc đó.
    """
    if not JWT_SECRET:
        logger.error("JWT_SECRET chưa được cấu hình — không thể xác thực token người dùng")
        return None
    try:
        parts = token.strip().split(".")
        if len(parts) != 3:
            return None
        signing_input = f"{parts[0]}.{parts[1]}".encode("utf-8")
        expected_sig = hmac.new(JWT_SECRET, signing_input, hashlib.sha512).digest()
        if not hmac.compare_digest(expected_sig, _b64url_decode(parts[2])):
            return None
        claims = json.loads(_b64url_decode(parts[1]).decode("utf-8"))
        if claims.get("typ") != "access":
            return None
        exp = claims.get("exp")
        if exp is not None and float(exp) < time.time():
            return None
        return claims
    except Exception as e:
        logger.warning("Xác thực token thất bại: %s", e)
        return None


def authorize_face_caller(authorization: Optional[str], x_internal_token: Optional[str]) -> dict:
    """Chấp nhận Core Service (token nội bộ) hoặc người dùng đã đăng nhập (JWT hợp lệ)."""
    if x_internal_token and hmac.compare_digest(x_internal_token, INTERNAL_API_TOKEN):
        return {"internal": True, "admin": True, "ec": None}
    if authorization and authorization.startswith("Bearer "):
        claims = verify_access_token(authorization.split(" ", 1)[1].strip())
        if claims:
            role = (claims.get("role") or "").upper()
            return {"internal": False, "admin": role in ("ADMIN", "HR_ADMIN"), "ec": claims.get("ec")}
    raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED,
                        detail="Yêu cầu đăng nhập để sử dụng dịch vụ khuôn mặt.")


class EnrollJsonRequest(BaseModel):
    employee_code: str = Field(..., description="Employee ID code e.g. 136ACT")
    full_name: Optional[str] = Field(None, description="Employee full name")
    department: Optional[str] = Field(None, description="Department name")
    frontal_image: str = Field(..., description="Frontal face image data URL or Base64")
    left_image: Optional[str] = Field(None, description="Left angle face image")
    right_image: Optional[str] = Field(None, description="Right angle face image")


class ActivateIdentityRequest(BaseModel):
    """Kích hoạt hồ sơ khuôn mặt đã được HR duyệt (chỉ Core gọi, có internal token)."""
    employee_code: str = Field(..., description="Employee ID code e.g. 136ACT")
    full_name: Optional[str] = Field(None, description="Employee full name")
    department: Optional[str] = Field(None, description="Department name")
    embedding: List[float] = Field(..., description="Vector 128D đã trích xuất lúc đăng ký")
    consent_at: Optional[str] = Field(None, description="Thời điểm nhân viên đồng ý (ISO-8601)")



# ====================================================
# COMPUTER VISION & BIOMETRICS HELPERS
# ====================================================
def decode_image_bytes(image_data: bytes) -> Optional[np.ndarray]:
    """Decodes raw bytes into BGR OpenCV image."""
    try:
        nparr = np.frombuffer(image_data, np.uint8)
        img = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        return img
    except Exception as e:
        logger.error("Error decoding image bytes: %s", e)
        return None


def decode_base64_image(b64_str: str) -> Optional[np.ndarray]:
    """Decodes data URL base64 image into BGR OpenCV image."""
    try:
        if "," in b64_str:
            b64_str = b64_str.split(",", 1)[1]
        raw_bytes = base64.b64decode(b64_str)
        return decode_image_bytes(raw_bytes)
    except Exception as e:
        logger.error("Error decoding base64 image: %s", e)
        return None


def decode_image_from_base64_or_bytes(image_data: Any) -> Optional[np.ndarray]:
    """Unified decoder supporting Base64 data URLs, raw base64 strings, or bytes."""
    if isinstance(image_data, bytes):
        return decode_image_bytes(image_data)
    elif isinstance(image_data, str):
        return decode_base64_image(image_data)
    return None


def check_liveness(frames: Optional[List[str]]) -> tuple[bool, str]:
    """
    Kiểm tra liveness bằng chuyển động giữa các frame liên tiếp.
    Nếu không có frames (hoặc chỉ gửi 1 frame), mặc định trả True để tương thích
    với các luồng kiểm tra tĩnh / kiểm tra 1 ảnh.
    """
    if not frames or len(frames) < 2:
        return True, ""

    images = []
    for f in frames[:5]:
        img = decode_base64_image(f)
        if img is not None:
            images.append(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY))
    if len(images) < 2:
        return True, ""

    diffs = []
    for a, b in zip(images, images[1:]):
        h = min(a.shape[0], b.shape[0])
        w = min(a.shape[1], b.shape[1])
        diff = cv2.absdiff(a[:h, :w], b[:h, :w])
        diffs.append(float(diff.mean()))
    max_motion = max(diffs) if diffs else 0.0
    if max_motion < LIVENESS_MOTION_THRESHOLD:
        return False, "Không phát hiện chuyển động thật — hãy nhìn vào camera và di chuyển nhẹ đầu"
    return True, ""


def check_image_quality(img: Optional[np.ndarray]) -> tuple[bool, Optional[str]]:
    """Evaluates image resolution, brightness, and sharpness."""
    if img is None:
        return False, "Không thể giải mã dữ liệu hình ảnh."
    h, w = img.shape[:2]
    if h < 48 or w < 48:
        return False, f"Độ phân giải ảnh quá thấp ({w}x{h} px). Yêu cầu tối thiểu 48x48 px."

    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    brightness = float(gray.mean())
    if brightness < 15.0:
        return False, f"Ảnh quá tối (độ sáng: {brightness:.1f}/255). Vui lòng chụp ở nơi đủ ánh sáng."
    if brightness > 250.0:
        return False, f"Ảnh bị lóa sáng quá mức (độ sáng: {brightness:.1f}/255)."

    blur_variance = float(cv2.Laplacian(gray, cv2.CV_64F).var())
    if blur_variance < 3.0:
        return False, f"Ảnh quá mờ, không đủ độ sắc nét để nhận diện (độ nét: {blur_variance:.1f})."

    return True, None


def enhance_image(img: np.ndarray) -> np.ndarray:
    """Applies mild adaptive histogram equalization (CLAHE) on the Y channel to normalize lighting."""
    try:
        ycrcb = cv2.cvtColor(img, cv2.COLOR_BGR2YCrCb)
        clahe = cv2.createCLAHE(clipLimit=2.0, tileGridSize=(8, 8))
        ycrcb[:, :, 0] = clahe.apply(ycrcb[:, :, 0])
        return cv2.cvtColor(ycrcb, cv2.COLOR_YCrCb2BGR)
    except Exception:
        return img


def calibrate_sface_score(raw_score: float) -> float:
    """
    Calibrates OpenCV SFace raw cosine similarity [-1.0, 1.0] to a biometric confidence percentage [0.0, 1.0].
    SFace official threshold for same-person match is 0.363 (cv::FaceRecognizerSF::FR_COSINE).
    - raw_score >= 0.363 maps to >= 0.85 (passing threshold in business rules).
    - raw_score < 0.363 maps to < 0.85 (rejected).
    """
    if raw_score >= SFACE_MATCH_COSINE_THRESHOLD:
        norm_ratio = min(1.0, max(0.0, (raw_score - SFACE_MATCH_COSINE_THRESHOLD) / (0.75 - SFACE_MATCH_COSINE_THRESHOLD)))
        conf = 0.85 + 0.13 * (norm_ratio ** 0.8)
        if raw_score > 0.75:
            conf = min(0.999, 0.98 + 0.019 * min(1.0, (raw_score - 0.75) / 0.25))
        return round(float(conf), 4)
    elif raw_score > 0.0:
        ratio = raw_score / SFACE_MATCH_COSINE_THRESHOLD
        conf = 0.20 + 0.64 * (ratio ** 1.1)
        return round(float(conf), 4)
    else:
        conf = max(0.0, 0.20 * (1.0 + raw_score))
        return round(float(conf), 4)


def extract_face_embedding(img: np.ndarray) -> tuple[Optional[np.ndarray], Optional[str]]:
    """
    Trích vector đặc trưng khuôn mặt bằng OpenCV YuNet + SFace (128D).
    Pipeline: YuNet detect (CLAHE + downscale 640px nếu cần) → SFace alignCrop → feature 128D chuẩn hoá.
    Fallback Haar/center-crop vẫn dùng chính SFace feature để vector luôn nằm trong cùng không gian 128D.
    """
    if recognizer is None:
        return None, "Mô hình nhận diện khuôn mặt SFace chưa sẵn sàng."

    h, w = img.shape[:2]

    # Stage 1: Try YuNet with native image
    faces = None
    if detector is not None:
        try:
            detector.setInputSize((w, h))
            _, faces = detector.detect(img)
        except Exception as e:
            logger.debug("YuNet native detection error: %s", e)

    # Stage 2: If no face found, try with CLAHE enhanced image
    if faces is None or len(faces) == 0:
        if detector is not None:
            try:
                enhanced = enhance_image(img)
                detector.setInputSize((w, h))
                _, faces = detector.detect(enhanced)
            except Exception as e:
                logger.debug("YuNet enhanced detection error: %s", e)

    # Stage 3: If no face found and image is large (>640px), downscale to 640 for detection
    if faces is None or len(faces) == 0:
        if detector is not None and max(h, w) > 640:
            try:
                scale = 640.0 / max(h, w)
                sw, sh = int(w * scale), int(h * scale)
                scaled = cv2.resize(img, (sw, sh))
                detector.setInputSize((sw, sh))
                _, s_faces = detector.detect(scaled)
                if s_faces is not None and len(s_faces) > 0:
                    faces = s_faces.copy()
                    faces[:, :14] = faces[:, :14] / scale
            except Exception as e:
                logger.debug("YuNet scaled detection error: %s", e)

    # Nếu YuNet đã nhận diện được mặt: align + trích vector bằng SFace
    if faces is not None and len(faces) > 0:
        try:
            best_face = sorted(faces, key=lambda f: f[2] * f[3], reverse=True)[0]
            aligned = recognizer.alignCrop(img, best_face)
            feature = recognizer.feature(aligned)
            feat_norm = feature[0]
            norm = np.linalg.norm(feat_norm)
            if norm > 0:
                feat_norm = feat_norm / norm
            return feat_norm.astype(np.float32), None
        except Exception as e:
            logger.warning("SFace alignCrop error: %s. Proceeding to fallback...", e)

    # Stage 4 Fallback: Haar Cascade hoặc center-crop, vẫn trích vector bằng SFace
    # để vector luôn nằm trong cùng không gian 128D của SFace.
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    detected_haar = face_cascade.detectMultiScale(gray, scaleFactor=1.1, minNeighbors=3, minSize=(36, 36))
    if len(detected_haar) > 0:
        faces_sorted = sorted(detected_haar, key=lambda f: f[2] * f[3], reverse=True)
        x, y, fw, fh = faces_sorted[0]
        face_roi = img[max(0, y):min(h, y+fh), max(0, x):min(w, x+fw)]
    else:
        # Center crop fallback
        cx, cy = w // 2, h // 2
        size = min(w, h) // 2
        face_roi = img[max(0, cy - size):min(h, cy + size), max(0, cx - size):min(w, cx + size)]

    if face_roi.size == 0:
        return None, "Không phát hiện khuôn mặt người trong ảnh. Vui lòng căn chỉnh lại góc máy."

    aligned_fallback = cv2.resize(face_roi, (112, 112))
    feature = recognizer.feature(aligned_fallback)
    feat_norm = feature[0]
    norm = np.linalg.norm(feat_norm)
    if norm > 0:
        feat_norm = feat_norm / norm
    return feat_norm.astype(np.float32), None


def detect_primary_face(img: np.ndarray) -> Optional[np.ndarray]:
    """Phát hiện khuôn mặt lớn nhất bằng YuNet (có landmark). Không thấy → None (không fallback)."""
    if detector is None or img is None:
        return None
    h, w = img.shape[:2]
    candidates = [(img, 1.0), (enhance_image(img), 1.0)]
    if max(h, w) > 640:
        scale = 640.0 / max(h, w)
        candidates.append((cv2.resize(img, (int(w * scale), int(h * scale))), scale))
    for src, scale in candidates:
        try:
            sh, sw = src.shape[:2]
            detector.setInputSize((sw, sh))
            _, faces = detector.detect(src)
            if faces is not None and len(faces) > 0:
                faces = faces.copy()
                if scale != 1.0:
                    faces[:, :14] = faces[:, :14] / scale
                return sorted(faces, key=lambda f: f[2] * f[3], reverse=True)[0]
        except Exception as e:
            logger.debug("YuNet detection error: %s", e)
    return None


def _skin_mask_ycrcb(region_bgr: np.ndarray) -> np.ndarray:
    """Mặt nạ điểm ảnh có màu da (YCrCb), chịu được nhiều tông da/ánh sáng."""
    ycrcb = cv2.cvtColor(region_bgr, cv2.COLOR_BGR2YCrCb)
    y, cr, cb = ycrcb[:, :, 0], ycrcb[:, :, 1], ycrcb[:, :, 2]
    return (y > 40) & (cr >= 133) & (cr <= 180) & (cb >= 77) & (cb <= 135)


def check_face_uncovered(img: np.ndarray, face: np.ndarray) -> tuple[bool, Optional[str]]:
    """
    Phát hiện khẩu trang / vật che mũi-miệng (chỉ dùng khi ĐĂNG KÝ khuôn mặt).
    Căn chỉnh mặt về 112x112 (SFace alignCrop: mắt y≈51, mũi y≈72, miệng y≈92), rồi đo tỉ lệ
    điểm ảnh giống da ở vùng mũi-miệng-cằm, so với màu da vùng trán/giữa hai mắt (luôn hở khi đeo khẩu trang).
    """
    if recognizer is None:
        return True, None
    try:
        aligned = recognizer.alignCrop(img, face)
    except Exception as e:
        logger.debug("alignCrop for mask check failed: %s", e)
        return True, None

    ref_region = aligned[30:50, 36:76]       # trán dưới + giữa hai mắt
    lower_region = aligned[68:106, 30:82]    # cánh mũi, miệng, cằm
    lower_skin_px = _skin_mask_ycrcb(lower_region)

    # So theo màu da riêng của người đó (Lab, có cả độ sáng) để chịu được tông da/ánh sáng khác nhau,
    # nhưng vẫn loại khẩu trang trắng/đen/xám (sắc độ trung tính nhưng độ sáng khác hẳn da).
    ref_lab = cv2.cvtColor(ref_region, cv2.COLOR_BGR2Lab).reshape(-1, 3).astype(np.float32)
    low_lab = cv2.cvtColor(lower_region, cv2.COLOR_BGR2Lab).reshape(-1, 3).astype(np.float32)
    d = low_lab - np.median(ref_lab, axis=0)
    dist = np.sqrt((0.5 * d[:, 0]) ** 2 + d[:, 1] ** 2 + d[:, 2] ** 2)
    similar_px = (dist < 16.0).reshape(lower_skin_px.shape)
    light_ok = (np.abs(d[:, 0]) < 60).reshape(lower_skin_px.shape)

    lower_ratio = float(((lower_skin_px & light_ok) | similar_px).mean())
    logger.info("Mask check: lower_skin_ratio=%.2f (min %.2f)", lower_ratio, MASK_MIN_SKIN_RATIO)
    if lower_ratio < MASK_MIN_SKIN_RATIO:
        return False, "Phát hiện khuôn mặt bị che (khẩu trang / tay / vật cản). Vui lòng tháo khẩu trang và để lộ toàn bộ mũi, miệng khi đăng ký."
    return True, None


def cosine_similarity(v1: np.ndarray, v2: np.ndarray) -> float:
    """Computes cosine similarity between two normalized vectors."""
    n1 = np.linalg.norm(v1)
    n2 = np.linalg.norm(v2)
    if n1 > 0:
        v1 = v1 / n1
    if n2 > 0:
        v2 = v2 / n2
    return float(np.dot(v1, v2))


# ====================================================
# BIOMETRIC ENDPOINTS
# ====================================================
@app.get("/health", summary="Health Check", tags=["System"])
def health_check():
    return {
        "status": "UP",
        "service": "ai-face-service",
        "engine": "OpenCV YuNet + SFace (128D ONNX)",
        "enrolled_employees": len(employee_db),
        "timestamp": datetime.now(timezone.utc).isoformat(),
    }


def _as_utc_iso(value):
    """Chuẩn hoá thời điểm về ISO 8601 UTC để client tự quy đổi sang +7.

    SQLite CURRENT_TIMESTAMP lưu UTC nhưng không kèm offset; nếu trả nguyên chuỗi,
    trình duyệt sẽ hiểu nhầm thành giờ địa phương và hiển thị lệch 7 giờ.
    """
    if not value:
        return None
    if isinstance(value, str):
        try:
            dt = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
        except ValueError:
            return value
    else:
        dt = value
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc).isoformat()


@app.get("/internal/face/identities", summary="List Enrolled Employees (internal)", tags=["Internal"])
def list_enrolled_employees(x_internal_token: Optional[str] = Header(None, alias="X-Internal-Token")):
    """Danh sách hồ sơ sinh trắc học — chỉ Core Service gọi, phục vụ màn quản lý của HR."""
    require_internal_token(x_internal_token)
    results = {}
    with sqlite3.connect(SQLITE_DB_FILE) as conn:
        cursor = conn.execute(
            "SELECT user_id, full_name, department, created_at FROM face_identities WHERE tenant_id = 'default'"
        )
        for r in cursor.fetchall():
            results[r[0]] = {
                "employee_code": r[0],
                "full_name": r[1],
                "department": r[2] or "Khối Kỹ Thuật",
                "has_face_vector": True,
                "enrolled_at": _as_utc_iso(r[3]),
            }

    for code, info in employee_db.items():
        if code not in results:
            results[code] = {
                "employee_code": info["employee_code"],
                "full_name": info["full_name"],
                "department": info["department"],
                "has_face_vector": "vector" in info,
                "enrolled_at": _as_utc_iso(info.get("enrolled_at")),
            }

    return list(results.values())


@app.delete("/internal/face/identities/{employee_code}", summary="Delete Enrolled Face Profile (internal)", tags=["Internal"])
async def delete_enrolled_employee(employee_code: str,
                                   x_internal_token: Optional[str] = Header(None, alias="X-Internal-Token")):
    """Xoá hồ sơ khuôn mặt khỏi SQLite, cache trong RAM và PostgreSQL — chỉ Core Service gọi."""
    require_internal_token(x_internal_token)
    code = employee_code.strip()
    deleted = False

    with sqlite3.connect(SQLITE_DB_FILE) as conn:
        cursor = conn.execute(
            "DELETE FROM face_identities WHERE tenant_id = 'default' AND LOWER(user_id) = LOWER(?)",
            (code,),
        )
        conn.commit()
        if cursor.rowcount > 0:
            deleted = True

    for k in list(employee_db.keys()):
        if k.lower() == code.lower():
            del employee_db[k]
            deleted = True

    if _db_pool:
        try:
            async with _db_pool.acquire() as conn:
                await conn.execute(
                    "UPDATE face_profiles SET status = 'reset' WHERE user_id IN (SELECT id FROM users WHERE LOWER(employee_code) = LOWER($1))",
                    code,
                )
                await conn.execute(
                    "UPDATE users SET face_enrolled = FALSE WHERE LOWER(employee_code) = LOWER($1)",
                    code,
                )
                deleted = True
        except Exception as e:
            logger.warning("Could not reset face_profile in postgres: %s", e)

    return {
        "status": "SUCCESS",
        "employee_code": code,
        "message": f"Đã xoá mẫu khuôn mặt cho nhân viên {code} thành công.",
    }


@app.post("/api/v1/face/verify-json", response_model=VerifyResponse, summary="1:N Face Verification (JSON)", tags=["Biometrics"])
def verify_face_json(payload: VerifyJsonRequest,
                     authorization: Optional[str] = Header(None),
                     x_internal_token: Optional[str] = Header(None, alias="X-Internal-Token")):
    """1:N automated facial identification. Requires an authenticated caller."""
    auth_ctx = authorize_face_caller(authorization, x_internal_token)
    img = decode_image_from_base64_or_bytes(payload.image)
    quality_ok, quality_err = check_image_quality(img)
    if not quality_ok:
        return VerifyResponse(
            is_matched=False,
            similarity_score=0.0,
            quality_passed=False,
            is_liveness_verified=False,
            error_code="QUALITY_FAILED",
            message=f"Chất lượng ảnh không đạt yêu cầu: {quality_err}",
        )

    liveness_ok, liveness_msg = check_liveness(payload.liveness_frames)
    if not liveness_ok:
        return VerifyResponse(
            is_matched=False,
            similarity_score=0.0,
            quality_passed=True,
            is_liveness_verified=False,
            error_code="LIVENESS_FAILED",
            message=liveness_msg or "Không phát hiện chuyển động thật — hãy nhìn vào camera và di chuyển nhẹ",
        )

    query_vec, err = extract_face_embedding(img)
    if query_vec is None:
        return VerifyResponse(
            is_matched=False,
            similarity_score=0.0,
            quality_passed=True,
            is_liveness_verified=liveness_ok,
            error_code="NO_FACE_DETECTED",
            message=err or "Không phát hiện được khuôn mặt người trong ảnh.",
        )

    # Collect all enrolled identities from all stores (SQLite + in-memory + JSON/PG)
    # Map: employee_code (lowercase) -> {"employee_code": ..., "full_name": ..., "department": ..., "vector": np.ndarray (128D)}
    candidates: Dict[str, Dict[str, Any]] = {}

    # 1. From SQLite
    with sqlite3.connect(SQLITE_DB_FILE) as conn:
        cursor = conn.execute(
            "SELECT user_id, full_name, department, embedding FROM face_identities WHERE tenant_id = 'default'"
        )
        for user_id, name, dept, emb_bytes in cursor.fetchall():
            vec = np.frombuffer(emb_bytes, dtype=np.float32)
            if len(vec) >= 128:
                vec = vec[:128]
                norm = np.linalg.norm(vec)
                if norm > 0:
                    vec = vec / norm
                candidates[user_id.lower()] = {
                    "employee_code": user_id,
                    "full_name": name,
                    "department": dept or "Khối Kỹ Thuật",
                    "vector": vec,
                }

    # 2. From employee_db (PostgreSQL / JSON)
    for emp_code, info in employee_db.items():
        k = emp_code.lower()
        if k not in candidates and "vector" in info and len(info["vector"]) >= 128:
            vec = np.array(info["vector"][:128], dtype=np.float32)
            norm = np.linalg.norm(vec)
            if norm > 0:
                vec = vec / norm
            candidates[k] = {
                "employee_code": info.get("employee_code", emp_code),
                "full_name": info.get("full_name", emp_code),
                "department": info.get("department", "Khối Kỹ Thuật"),
                "vector": vec,
            }

    effective_threshold = (
        float(payload.similarity_threshold)
        if payload.similarity_threshold is not None and payload.similarity_threshold > 0
        else float(os.environ.get("FACE_SIMILARITY_THRESHOLD", "0.85"))
    )

    # Người dùng thường chỉ được đối chiếu với CHÍNH mình — tránh dò danh tính
    # đồng nghiệp từ ảnh. Core (internal) và Admin/HR được phép 1:N để phát hiện
    # chấm công hộ.
    allow_cross_identity = auth_ctx["internal"] or auth_ctx["admin"]
    if not allow_cross_identity:
        expected_code = (auth_ctx.get("ec") or "").strip().lower() or None
        if not expected_code:
            raise HTTPException(status_code=403, detail="Tài khoản chưa gắn mã nhân viên để đối chiếu khuôn mặt.")
    else:
        expected_code = payload.expected_employee_code.strip().lower() if payload.expected_employee_code else None

    # Step 1: Targeted 1:1 check for logged-in user
    expected_candidate = candidates.get(expected_code) if expected_code else None
    expected_conf = 0.0
    expected_raw = -1.0

    if expected_candidate is not None:
        expected_raw = float(np.dot(query_vec, expected_candidate["vector"]))
        expected_conf = calibrate_sface_score(expected_raw)

    # Step 2: 1:N check across all enrolled employees
    best_cand = None
    best_raw = -1.0
    best_conf = 0.0

    for code_k, cand in candidates.items():
        raw_score = float(np.dot(query_vec, cand["vector"]))
        conf = calibrate_sface_score(raw_score)
        if conf > best_conf:
            best_conf = conf
            best_raw = raw_score
            best_cand = cand

    # Step 3: Match decision & Proxy Punch detection
    if expected_candidate is not None:
        # Case A: Logged-in user matches their own enrolled face
        if expected_conf >= effective_threshold:
            return VerifyResponse(
                is_matched=True,
                similarity_score=expected_conf,
                quality_passed=True,
                matched_employee=EmployeeFaceProfile(
                    employee_code=expected_candidate["employee_code"],
                    full_name=expected_candidate["full_name"],
                    department=expected_candidate["department"],
                    confidence_score=expected_conf,
                    is_liveness_verified=liveness_ok,
                ),
                is_liveness_verified=liveness_ok,
                is_proxy_punch_detected=False,
                message=f"Nhận diện thành công nhân viên: {expected_candidate['full_name']} ({expected_candidate['employee_code']})",
            )

        # Case B: Face does NOT match logged-in user, but matches another enrolled employee strongly
        if allow_cross_identity and best_cand is not None and best_cand["employee_code"].lower() != expected_code and best_conf >= effective_threshold and best_conf > (expected_conf + 0.10):
            return VerifyResponse(
                is_matched=False,
                similarity_score=best_conf,
                quality_passed=True,
                matched_employee=EmployeeFaceProfile(
                    employee_code=best_cand["employee_code"],
                    full_name=best_cand["full_name"],
                    department=best_cand["department"],
                    confidence_score=best_conf,
                    is_liveness_verified=liveness_ok,
                ),
                is_liveness_verified=liveness_ok,
                is_proxy_punch_detected=True,
                error_code="PROXY_PUNCH_DETECTED",
                message=f"Phát hiện chấm công hộ! Khuôn mặt khớp với {best_cand['full_name']} ({best_cand['employee_code']}), không khớp tài khoản đăng nhập.",
            )

        # Case C: Not proxy punch, just didn't reach threshold
        return VerifyResponse(
            is_matched=False,
            similarity_score=round(max(0.0, expected_conf), 4),
            quality_passed=True,
            is_liveness_verified=liveness_ok,
            matched_employee=None,
            is_proxy_punch_detected=False,
            error_code="FACE_NOT_MATCHED",
            message=f"Khuôn mặt chưa khớp hồ sơ ({expected_conf:.1%}) thấp hơn ngưỡng quy định ({effective_threshold:.0%}). Vui lòng giữ thẳng mặt trước camera và chụp lại.",
        )
    else:
        # 1:N Identification without expected employee
        if best_cand is not None and best_conf >= effective_threshold:
            return VerifyResponse(
                is_matched=True,
                similarity_score=best_conf,
                quality_passed=True,
                matched_employee=EmployeeFaceProfile(
                    employee_code=best_cand["employee_code"],
                    full_name=best_cand["full_name"],
                    department=best_cand["department"],
                    confidence_score=best_conf,
                    is_liveness_verified=liveness_ok,
                ),
                is_liveness_verified=liveness_ok,
                is_proxy_punch_detected=False,
                message=f"Nhận diện thành công nhân viên: {best_cand['full_name']} ({best_cand['employee_code']})",
            )
        else:
            return VerifyResponse(
                is_matched=False,
                similarity_score=round(max(0.0, best_conf), 4),
                quality_passed=True,
                is_liveness_verified=liveness_ok,
                matched_employee=None,
                is_proxy_punch_detected=False,
                error_code="FACE_NOT_MATCHED",
                message=f"Khuôn mặt chưa được đăng ký trong hệ thống hoặc độ tương đồng ({best_conf:.1%}) thấp hơn ngưỡng quy định ({effective_threshold:.0%}).",
            )


@app.post("/api/v1/face/verify", response_model=VerifyResponse, summary="1:N Face Verification (Multipart)", tags=["Biometrics"])
async def verify_face_multipart(
    image: UploadFile = File(...),
    expected_employee_code: Optional[str] = Form(None),
    authorization: Optional[str] = Header(None),
    x_internal_token: Optional[str] = Header(None, alias="X-Internal-Token"),
):
    """Multipart form-data wrapper for face verification."""
    data = await image.read()
    b64_str = base64.b64encode(data).decode("utf-8")
    payload = VerifyJsonRequest(image=b64_str, expected_employee_code=expected_employee_code)
    return verify_face_json(payload, authorization, x_internal_token)


@app.post("/api/v1/face/enroll-json", response_model=EnrollResponse, summary="Biometric Enrollment (JSON)", tags=["Biometrics"])
async def enroll_face_json(payload: EnrollJsonRequest,
                           authorization: Optional[str] = Header(None),
                           x_internal_token: Optional[str] = Header(None, alias="X-Internal-Token")):
    """Registers an employee biometric profile. Requires an authenticated caller."""
    auth_ctx = authorize_face_caller(authorization, x_internal_token)
    if not auth_ctx["internal"]:
        # Chỉ chính chủ hoặc Admin/HR mới được đăng ký khuôn mặt.
        token_ec = (auth_ctx.get("ec") or "").strip().lower()
        if not auth_ctx["admin"] and token_ec != payload.employee_code.strip().lower():
            raise HTTPException(
                status_code=403,
                detail=f"Không được đăng ký khuôn mặt hộ người khác. Tài khoản đăng nhập là {auth_ctx.get('ec')}, không thể đăng ký cho {payload.employee_code}."
            )

    img = decode_image_from_base64_or_bytes(payload.frontal_image)
    quality_ok, quality_err = check_image_quality(img)
    if not quality_ok:
        raise HTTPException(status_code=400, detail=quality_err)

    # Đăng ký: phải thấy rõ khuôn mặt và KHÔNG đeo khẩu trang / che mũi-miệng.
    # (Chấm công không kiểm tra khẩu trang — chỉ áp dụng lúc đăng ký mẫu.)
    face = detect_primary_face(img)
    if face is None:
        raise HTTPException(status_code=400, detail="Không phát hiện rõ khuôn mặt trong ảnh. Vui lòng nhìn thẳng vào camera, đủ ánh sáng.")
    uncovered, cover_err = check_face_uncovered(img, face)
    if not uncovered:
        raise HTTPException(status_code=400, detail=cover_err)

    feature, err = extract_face_embedding(img)
    if feature is None:
        raise HTTPException(status_code=400, detail=err or "Không phát hiện khuôn mặt trong ảnh chính diện.")

    features = [feature]

    if payload.left_image:
        try:
            l_img = decode_image_from_base64_or_bytes(payload.left_image)
            l_feat, _ = extract_face_embedding(l_img)
            if l_feat is not None and len(l_feat) == len(feature):
                features.append(l_feat)
        except Exception as e:
            logger.warning("Left angle feature extraction skipped: %s", e)

    if payload.right_image:
        try:
            r_img = decode_image_from_base64_or_bytes(payload.right_image)
            r_feat, _ = extract_face_embedding(r_img)
            if r_feat is not None and len(r_feat) == len(feature):
                features.append(r_feat)
        except Exception as e:
            logger.warning("Right angle feature extraction skipped: %s", e)

    # For single frontal image enrollment, augment with horizontally mirrored image to achieve pose/lighting symmetry
    if not payload.left_image and not payload.right_image:
        try:
            flipped_img = cv2.flip(img, 1)
            f_feat, _ = extract_face_embedding(flipped_img)
            if f_feat is not None and len(f_feat) == len(feature):
                features.append(f_feat)
        except Exception as ex:
            logger.debug("Flipped feature extraction skipped: %s", ex)

    avg_feature = np.mean(features, axis=0)
    norm = np.linalg.norm(avg_feature)
    if norm > 0:
        avg_feature = avg_feature / norm

    full_name = payload.full_name or f"Nhân Viên {payload.employee_code}"
    vec_list = avg_feature.tolist()
    dim = len(avg_feature)

    # KHÔNG ghi hồ sơ ở đây: đăng ký chỉ trích xuất vector để Core lưu vào
    # face_enrollment_requests (pending). Hồ sơ chỉ được kích hoạt khi HR duyệt
    # qua POST /internal/face/identity/activate.
    logger.info("Extracted biometric vector for %s (%s) [%dD] — awaiting HR approval",
                full_name, payload.employee_code, dim)
    return EnrollResponse(
        status="EXTRACTED",
        employee_code=payload.employee_code,
        full_name=full_name,
        message=f"Đã trích xuất vector khuôn mặt {dim}D cho {full_name} ({payload.employee_code}). Hồ sơ chờ HR duyệt.",
        vector_dimensions=dim,
        embedding=vec_list,
    )


@app.post("/api/v1/face/enroll", response_model=EnrollResponse, summary="Biometric Enrollment (Multipart)", tags=["Biometrics"])
async def enroll_face_multipart(
    employee_code: str = Form(...),
    full_name: Optional[str] = Form(None),
    department: Optional[str] = Form(None),
    frontal_image: UploadFile = File(...),
    left_image: Optional[UploadFile] = File(None),
    right_image: Optional[UploadFile] = File(None),
    authorization: Optional[str] = Header(None),
    x_internal_token: Optional[str] = Header(None, alias="X-Internal-Token"),
):
    """Multipart form-data wrapper for biometric enrollment."""
    data = await frontal_image.read()
    b64_str = base64.b64encode(data).decode("utf-8")
    l_b64 = None
    if left_image:
        l_b64 = base64.b64encode(await left_image.read()).decode("utf-8")
    r_b64 = None
    if right_image:
        r_b64 = base64.b64encode(await right_image.read()).decode("utf-8")

    payload = EnrollJsonRequest(
        employee_code=employee_code,
        full_name=full_name,
        department=department,
        frontal_image=b64_str,
        left_image=l_b64,
        right_image=r_b64,
    )
    return await enroll_face_json(payload, authorization, x_internal_token)


# ====================================================
# INTERNAL — chỉ Core Service gọi sau khi HR duyệt khuôn mặt
# ====================================================
@app.post("/internal/face/identity/activate",
          summary="Kích hoạt hồ sơ khuôn mặt đã được HR duyệt",
          tags=["Internal"])
async def activate_identity(payload: ActivateIdentityRequest,
                            x_internal_token: Optional[str] = Header(None)):
    """Ghi danh tính thành hồ sơ active. Idempotent — gọi lại sau retry vẫn an toàn."""
    if not x_internal_token or not hmac.compare_digest(x_internal_token, INTERNAL_API_TOKEN):
        raise HTTPException(status_code=403, detail="Internal token không hợp lệ.")

    vec = [float(v) for v in payload.embedding]
    if len(vec) < 32:
        raise HTTPException(status_code=400, detail="Vector khuôn mặt không hợp lệ.")

    arr = np.asarray(vec, dtype=np.float32)
    norm = float(np.linalg.norm(arr))
    if norm > 0:
        arr = arr / norm
    vec_list = arr.tolist()

    full_name = payload.full_name or f"Nhân Viên {payload.employee_code}"
    department = payload.department or "Khối Kỹ Thuật"

    stored = await persist_employee_to_db(payload.employee_code, vec_list, payload.consent_at)
    if not stored:
        raise HTTPException(
            status_code=503,
            detail="Không ghi được hồ sơ khuôn mặt vào PostgreSQL — kiểm tra kết nối CSDL của AI Face Service.",
        )

    _store_identity_local(payload.employee_code, full_name, department, vec_list)
    save_db()

    logger.info("Activated HR-approved biometric profile for %s (%s) [%dD]",
                full_name, payload.employee_code, len(vec_list))
    return {
        "status": "ACTIVE",
        "employee_code": payload.employee_code,
        "full_name": full_name,
        "vector_dimensions": len(vec_list),
        "message": "Đã kích hoạt hồ sơ khuôn mặt để chấm công.",
    }


if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8000)
