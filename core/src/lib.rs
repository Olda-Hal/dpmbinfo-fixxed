use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use serde_json::{json, Value};
use std::fs;
use std::io::Read;
use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

const BASE_DPMBINFO: &str = "https://dpmbinfo.dpmb.cz/api/v2";
const BASE_BRNOID: &str = "https://www.brnoid.cz/outer-api.php";
const CLIENT_ID: &str = "NmQ2YTMxNTUtZjA4Zi00ZWJlLTljMjYtZDEzMTE0ODc5MjJl";
const UA: &str = "cz.dpmb.dpmbinfo/5.0.27";
const BRNOID_BASIC: &str = "DPMBinfo:h3nJFkPBi9NkSXaT77pA";
const STOPS_TTL_SECS: u64 = 7 * 24 * 3600;
const EVIDENCE_TTL_SECS: u64 = 24 * 3600;

fn to_jstring(env: &mut JNIEnv, s: String) -> jstring {
    match env.new_string(s) {
        Ok(js) => js.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn jstring_to_string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn err_json(msg: &str) -> String {
    json!({ "__error__": msg }).to_string()
}

fn agent_get(url: &str) -> ureq::Agent {
    let _ = url;
    ureq::AgentBuilder::new()
        .timeout_connect(std::time::Duration::from_secs(8))
        .timeout(std::time::Duration::from_secs(20))
        .user_agent(UA)
        .build()
}

fn http_get(url: &str) -> Result<String, String> {
    let resp = agent_get(url)
        .get(url)
        .set("X-ClientId", CLIENT_ID)
        .set("User-agent", UA)
        .set("x-app-build", "704")
        .set("x-app-version", "5.0.27")
        .set("x-app-env", "prod")
        .set("x-app-platform", "android")
        .call()
        .map_err(|e| format!("{e}"))?;
    resp.into_string().map_err(|e| format!("{e}"))
}

fn http_post_json(url: &str, body: &str) -> Result<String, String> {
    let resp = agent_get(url)
        .post(url)
        .set("X-ClientId", CLIENT_ID)
        .set("User-agent", UA)
        .set("x-app-build", "704")
        .set("x-app-version", "5.0.27")
        .set("x-app-env", "prod")
        .set("x-app-platform", "android")
        .set("Content-Type", "application/json")
        .send_string(body)
        .map_err(|e| format!("{e}"))?;
    resp.into_string().map_err(|e| format!("{e}"))
}

fn http_get_raw(url: &str, headers: &[(&str, &str)]) -> Result<String, String> {
    let mut req = agent_get(url).get(url);
    for (k, v) in headers {
        req = req.set(k, v);
    }
    let resp = req.call().map_err(|e| format!("{e}"))?;
    resp.into_string().map_err(|e| format!("{e}"))
}

fn base64(input: &str) -> String {
    const T: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let b = input.as_bytes();
    let mut out = String::new();
    let mut i = 0;
    while i < b.len() {
        let b0 = b[i] as u32;
        let b1 = if i + 1 < b.len() { b[i + 1] as u32 } else { 0 };
        let b2 = if i + 2 < b.len() { b[i + 2] as u32 } else { 0 };
        let n = (b0 << 16) | (b1 << 8) | b2;
        out.push(T[((n >> 18) & 63) as usize] as char);
        out.push(T[((n >> 12) & 63) as usize] as char);
        out.push(if i + 1 < b.len() { T[((n >> 6) & 63) as usize] as char } else { '=' });
        out.push(if i + 2 < b.len() { T[(n & 63) as usize] as char } else { '=' });
        i += 3;
    }
    out
}

fn url_encode(s: &str) -> String {
    let mut out = String::new();
    for &b in s.as_bytes() {
        let c = b as char;
        if c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.' | '~') {
            out.push(c);
        } else {
            out.push('%');
            out.push_str(&format!("{:02X}", b));
        }
    }
    out
}

fn fold_char(c: char) -> char {
    match c {
        'á' | 'à' | 'â' | 'ä' | 'ã' | 'å' => 'a',
        'č' | 'ç' => 'c',
        'ď' => 'd',
        'é' | 'è' | 'ê' | 'ë' | 'ě' => 'e',
        'í' | 'ì' | 'î' | 'ï' => 'i',
        'ň' | 'ñ' => 'n',
        'ó' | 'ò' | 'ô' | 'ö' | 'õ' => 'o',
        'ř' => 'r',
        'š' => 's',
        'ť' => 't',
        'ú' | 'ù' | 'û' | 'ü' | 'ů' => 'u',
        'ý' | 'ÿ' => 'y',
        'ž' => 'z',
        'ł' => 'l',
        _ => c,
    }
}

fn normalize(s: &str) -> String {
    s.chars()
        .flat_map(|c| c.to_lowercase())
        .map(fold_char)
        .collect::<String>()
}

fn haversine_m(lat1: f64, lon1: f64, lat2: f64, lon2: f64) -> f64 {
    let r = 6371000.0;
    let p1 = lat1.to_radians();
    let p2 = lat2.to_radians();
    let dp = (lat2 - lat1).to_radians();
    let dl = (lon2 - lon1).to_radians();
    let a = (dp / 2.0).sin().powi(2) + p1.cos() * p2.cos() * (dl / 2.0).sin().powi(2);
    r * 2.0 * a.sqrt().atan2((1.0 - a).sqrt())
}

fn cache_dir_from_arg(env: &mut JNIEnv, arg: &JString) -> PathBuf {
    PathBuf::from(jstring_to_string(env, arg))
}

fn get_alerts() -> String {
    match http_get(&format!("{BASE_DPMBINFO}/alerts")) {
        Ok(s) => s,
        Err(e) => err_json(&e),
    }
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_ping(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    to_jstring(&mut env, "pong".to_string())
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getAlerts(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    to_jstring(&mut env, get_alerts())
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getEvents(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let out = http_get(&format!("{BASE_DPMBINFO}/events")).unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getDiversions(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let out = http_get(&format!("{BASE_DPMBINFO}/diversions")).unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getVehicles(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let out = http_get(&format!("{BASE_DPMBINFO}/vehicles")).unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getVehicleHistory(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
) -> jstring {
    let id = jstring_to_string(&mut env, &id);
    let out = http_get(&format!("{BASE_DPMBINFO}/vehiclehistory?vehicleid={}", url_encode(&id)))
        .unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getDepartures(
    mut env: JNIEnv,
    _class: JClass,
    stop_id: JString,
    post_id: JString,
) -> jstring {
    let stop_id = jstring_to_string(&mut env, &stop_id);
    let post_id = jstring_to_string(&mut env, &post_id);
    let out = http_get(&format!(
        "{BASE_DPMBINFO}/departures?stopId={}&postId={}",
        url_encode(&stop_id),
        url_encode(&post_id)
    ))
    .unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_searchConnections(
    mut env: JNIEnv,
    _class: JClass,
    body: JString,
) -> jstring {
    let body = jstring_to_string(&mut env, &body);
    let out = http_post_json(&format!("{BASE_DPMBINFO}/connections"), &body)
        .unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_handleConnections(
    mut env: JNIEnv,
    _class: JClass,
    body: JString,
) -> jstring {
    let body = jstring_to_string(&mut env, &body);
    let out = http_post_json(&format!("{BASE_DPMBINFO}/connections/handle"), &body)
        .unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

fn read_if_fresh(cache: &PathBuf, ttl: u64) -> Option<String> {
    let meta = fs::read_to_string(cache.join("meta.txt")).ok()?;
    let ts: u64 = meta.trim().parse().ok()?;
    if now_secs().saturating_sub(ts) > ttl {
        return None;
    }
    fs::read_to_string(cache.join("evidence.json")).ok()
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getEvidence(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
) -> jstring {
    let dir = cache_dir_from_arg(&mut env, &cache_dir);
    let file = dir.join("evidence.json");
    if let Some(s) = read_if_fresh(&dir, EVIDENCE_TTL_SECS) {
        return to_jstring(&mut env, s);
    }
    match http_get(&format!("{BASE_DPMBINFO}/evidence")) {
        Ok(s) => {
            if s.trim_start().starts_with('{') {
                let _ = fs::create_dir_all(&dir);
                let _ = fs::write(&file, &s);
                let _ = fs::write(dir.join("meta.txt"), now_secs().to_string());
            }
            to_jstring(&mut env, s)
        }
        Err(e) => {
            // fall back to stale cache
            if let Ok(s) = fs::read_to_string(&file) {
                return to_jstring(&mut env, s);
            }
            to_jstring(&mut env, err_json(&e))
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_prepareStops(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
) -> jstring {
    let dir = cache_dir_from_arg(&mut env, &cache_dir);
    let stops_file = dir.join("stops.tsv");
    let lines_file = dir.join("lines.tsv");
    let meta_file = dir.join("stops.meta");
    let fresh = fs::read_to_string(&meta_file)
        .ok()
        .and_then(|t| t.trim().strip_prefix("v2:").and_then(|v| v.parse::<u64>().ok()))
        .map(|ts| now_secs().saturating_sub(ts) <= STOPS_TTL_SECS)
        .unwrap_or(false);
    if fresh && stops_file.exists() && lines_file.exists() {
        return to_jstring(&mut env, "OK".to_string());
    }
    let res = (|| -> Result<(), String> {
        let stops_json = http_get(&format!("{BASE_DPMBINFO}/stops"))?;
        let lines_json = http_get(&format!("{BASE_DPMBINFO}/lines"))?;
        let aliases_json = http_get(&format!("{BASE_DPMBINFO}/linealiases")).ok();
        let stops_v: Value = serde_json::from_str(&stops_json).map_err(|e| e.to_string())?;
        let lines_v: Value = serde_json::from_str(&lines_json).map_err(|e| e.to_string())?;

        // lineId -> (name, color, textColor)
        let mut id_map: std::collections::HashMap<i64, (String, String, String)> =
            std::collections::HashMap::new();
        if let Some(arr) = lines_v.get("lines").and_then(|v| v.as_array()) {
            for l in arr {
                if let Some(id) = l.get("lineId").and_then(|v| v.as_i64()) {
                    let name = l.get("lineName").and_then(|v| v.as_str()).unwrap_or("").to_string();
                    let color = l.get("color").and_then(|v| v.as_str()).unwrap_or("#3A71B2").to_string();
                    let text = l.get("textColor").and_then(|v| v.as_str()).unwrap_or("#FFFFFF").to_string();
                    let active = l.get("isActive").and_then(|v| v.as_bool()).unwrap_or(false);
                    let entry = id_map.entry(id);
                    match entry {
                        std::collections::hash_map::Entry::Vacant(e) => {
                            e.insert((name, color, text));
                        }
                        std::collections::hash_map::Entry::Occupied(mut e) => {
                            if active || e.get().0.is_empty() {
                                e.insert((name, color, text));
                            }
                        }
                    }
                }
            }
        }
        if let Some(adj) = aliases_json {
            if let Ok(av) = serde_json::from_str::<Value>(&adj) {
                if let Some(arr) = av.get("lineAliases").and_then(|v| v.as_array()) {
                    for l in arr {
                        if let Some(id) = l.get("lineId").and_then(|v| v.as_i64()) {
                            let name = l.get("lineName").and_then(|v| v.as_str()).unwrap_or("").to_string();
                            let color = l.get("color").and_then(|v| v.as_str()).unwrap_or("#3A71B2").to_string();
                            let text = l.get("textColor").and_then(|v| v.as_str()).unwrap_or("#FFFFFF").to_string();
                            id_map.entry(id).or_insert((name, color, text));
                        }
                    }
                }
            }
        }
        let _ = fs::create_dir_all(&dir);
        let mut lines_out = String::new();
        let mut name_map: std::collections::HashMap<i64, String> = std::collections::HashMap::new();
        for (id, (name, color, text)) in &id_map {
            lines_out.push_str(&format!("{}\t{}\t{}\t{}\n", id, name, color, text));
            name_map.insert(*id, name.clone());
        }
        fs::write(&lines_file, lines_out).map_err(|e| e.to_string())?;

        let mut stops_out = String::new();
        if let Some(arr) = stops_v.get("stops").and_then(|v| v.as_array()) {
            for s in arr {
                let is_public = s.get("isPublic").and_then(|v| v.as_bool()).unwrap_or(false);
                if !is_public {
                    continue;
                }
                let id = s.get("id").and_then(|v| v.as_i64()).unwrap_or(0);
                let name = s.get("name").and_then(|v| v.as_str()).unwrap_or("").replace('\t', " ");
                let lat = s.get("latitude").and_then(|v| v.as_f64()).unwrap_or(0.0);
                let lon = s.get("longitude").and_then(|v| v.as_f64()).unwrap_or(0.0);
                let mut names: Vec<String> = Vec::new();
                if let Some(ids) = s.get("lines").and_then(|v| v.as_array()) {
                    for lid in ids {
                        if let Some(l) = lid.as_i64() {
                            if let Some(n) = name_map.get(&l) {
                                names.push(n.clone());
                            } else {
                                names.push(l.to_string());
                            }
                        }
                    }
                }
                stops_out.push_str(&format!(
                    "{}\t{}\t{:.6}\t{:.6}\t{}\n",
                    id,
                    name,
                    lat,
                    lon,
                    names.join(",")
                ));
            }
        }
        fs::write(&stops_file, stops_out).map_err(|e| e.to_string())?;
        fs::write(&meta_file, format!("v2:{}", now_secs())).map_err(|e| e.to_string())?;
        Ok(())
    })();
    match res {
        Ok(()) => to_jstring(&mut env, "OK".to_string()),
        Err(e) => to_jstring(&mut env, err_json(&e)),
    }
}

#[derive(Clone)]
struct StopRow {
    id: i64,
    name: String,
    lat: f64,
    lon: f64,
    lines: String,
}

fn load_stops(dir: &PathBuf) -> Result<Vec<StopRow>, String> {
    let data = fs::read_to_string(dir.join("stops.tsv"))
        .map_err(|_| "Zastávky nejsou stažené".to_string())?;
    let mut out = Vec::with_capacity(4200);
    for line in data.lines() {
        let mut it = line.splitn(5, '\t');
        let id = it.next().and_then(|s| s.parse::<i64>().ok()).unwrap_or(0);
        let name = it.next().unwrap_or("").to_string();
        let lat = it.next().and_then(|s| s.parse::<f64>().ok()).unwrap_or(0.0);
        let lon = it.next().and_then(|s| s.parse::<f64>().ok()).unwrap_or(0.0);
        let lines = it.next().unwrap_or("").to_string();
        if id != 0 {
            out.push(StopRow { id, name, lat, lon, lines });
        }
    }
    Ok(out)
}

fn stop_json(s: &StopRow, dist: Option<f64>) -> Value {
    let mut v = json!({
        "id": s.id,
        "name": s.name,
        "lat": s.lat,
        "lon": s.lon,
    });
    if let Some(d) = dist {
        v["dist"] = json!(d.round());
    }
    v
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_searchStops(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    query: JString,
    lat_s: JString,
    lon_s: JString,
) -> jstring {
    let dir = cache_dir_from_arg(&mut env, &cache_dir);
    let query = jstring_to_string(&mut env, &query);
    let lat_s = jstring_to_string(&mut env, &lat_s);
    let lon_s = jstring_to_string(&mut env, &lon_s);
    let lat = lat_s.parse::<f64>().ok();
    let lon = lon_s.parse::<f64>().ok();
    let result = (|| -> Result<Value, String> {
        let stops = load_stops(&dir)?;
        let tokens: Vec<String> = query
            .split_whitespace()
            .map(normalize)
            .filter(|t| !t.is_empty())
            .collect();
        let loc = match (lat, lon) {
            (Some(a), Some(b)) if a.is_finite() && b.is_finite() && (a != 0.0 || b != 0.0) => Some((a, b)),
            _ => None,
        };
        if tokens.is_empty() {
            let mut seen = std::collections::HashSet::new();
            let mut arr: Vec<Value> = Vec::new();
            if let Some((la, lo)) = loc {
                let mut near: Vec<(f64, &StopRow)> = stops
                    .iter()
                    .map(|s| (haversine_m(la, lo, s.lat, s.lon), s))
                    .collect();
                near.sort_by(|a, b| a.0.partial_cmp(&b.0).unwrap_or(std::cmp::Ordering::Equal));
                for (d, s) in near.iter() {
                    if !seen.insert(normalize(&s.name)) {
                        continue;
                    }
                    arr.push(stop_json(s, Some(*d)));
                }
            } else {
                let mut all: Vec<&StopRow> = stops.iter().collect();
                all.sort_by(|a, b| normalize(&a.name).cmp(&normalize(&b.name)).then(a.name.cmp(&b.name)));
                for s in all {
                    if !seen.insert(normalize(&s.name)) {
                        continue;
                    }
                    arr.push(stop_json(s, None));
                }
            }
            return Ok(Value::Array(arr));
        }
        // original behavior: every query word must be a prefix of a (later) word in the stop name
        let mut hits: Vec<&StopRow> = Vec::new();
        for s in &stops {
            let words: Vec<String> = s
                .name
                .split(|c: char| !c.is_alphanumeric())
                .filter(|w| !w.is_empty())
                .map(normalize)
                .collect();
            let mut wi = 0usize;
            let mut matched = true;
            for tok in &tokens {
                let mut found = false;
                while wi < words.len() {
                    if words[wi].starts_with(tok.as_str()) {
                        found = true;
                        wi += 1;
                        break;
                    }
                    wi += 1;
                }
                if !found {
                    matched = false;
                    break;
                }
            }
            if matched {
                hits.push(s);
            }
        }
        hits.sort_by(|a, b| normalize(&a.name).cmp(&normalize(&b.name)).then(a.name.cmp(&b.name)));
        let arr: Vec<Value> = hits.iter().map(|s| stop_json(s, None)).collect();
        Ok(Value::Array(arr))
    })();
    let out = match result {
        Ok(v) => v.to_string(),
        Err(e) => err_json(&e),
    };
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getStopCoords(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    ids_csv: JString,
) -> jstring {
    let dir = cache_dir_from_arg(&mut env, &cache_dir);
    let ids_s = jstring_to_string(&mut env, &ids_csv);
    let out = (|| -> Result<Value, String> {
        let stops = load_stops(&dir)?;
        let mut map = serde_json::Map::new();
        let wanted: std::collections::HashSet<i64> = ids_s
            .split(',')
            .filter_map(|x| x.trim().parse::<i64>().ok())
            .collect();
        for s in stops.iter() {
            if wanted.contains(&s.id) {
                map.insert(s.id.to_string(), json!([s.lat, s.lon]));
            }
        }
        Ok(Value::Object(map))
    })()
    .unwrap_or_else(|e| json!({ "__error__": e }));
    to_jstring(&mut env, out.to_string())
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getStopInfo(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    stop_id: JString,
) -> jstring {
    let dir = cache_dir_from_arg(&mut env, &cache_dir);
    let id_s = jstring_to_string(&mut env, &stop_id);
    let out = (|| -> Result<Value, String> {
        let id = id_s.trim().parse::<i64>().unwrap_or(0);
        let stops = load_stops(&dir)?;
        if let Some(s) = stops.iter().find(|s| s.id == id) {
            Ok(json!({"name": s.name, "lat": s.lat, "lon": s.lon}))
        } else {
            Err("Zastávka nenalezena".to_string())
        }
    })()
    .unwrap_or_else(|e| json!({ "__error__": e }));
    to_jstring(&mut env, out.to_string())
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_getLineColors(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
) -> jstring {
    let dir = cache_dir_from_arg(&mut env, &cache_dir);
    let out = (|| -> Result<Value, String> {
        let data = fs::read_to_string(dir.join("lines.tsv"))
            .map_err(|_| "Linky nejsou stažené".to_string())?;
        let mut map = serde_json::Map::new();
        for line in data.lines() {
            let mut it = line.splitn(4, '\t');
            let _id = it.next();
            let name = it.next().unwrap_or("");
            let color = it.next().unwrap_or("#3A71B2");
            let text = it.next().unwrap_or("#FFFFFF");
            if !name.is_empty() {
                map.insert(name.to_string(), json!([color, text]));
            }
        }
        Ok(Value::Object(map))
    })()
    .unwrap_or_else(|e| json!({ "__error__": e }));
    to_jstring(&mut env, out.to_string())
}

#[no_mangle]
pub extern "system" fn Java_cz_dpmb_nativeapp_Core_brnoIdAuth(
    mut env: JNIEnv,
    _class: JClass,
    email: JString,
    password: JString,
) -> jstring {
    let email = jstring_to_string(&mut env, &email);
    let password = jstring_to_string(&mut env, &password);
    let url = format!(
        "{}?email={}&password={}&action=dpmbinfo",
        BASE_BRNOID,
        url_encode(email.trim()),
        url_encode(&password)
    );
    let auth = format!("Basic {}", base64(BRNOID_BASIC));
    let out = http_get_raw(
        &url,
        &[
            ("Authorization", &auth),
            ("User-agent", UA),
            ("x-app-build", "704"),
            ("x-app-version", "5.0.27"),
            ("x-app-env", "prod"),
            ("x-app-platform", "android"),
        ],
    )
    .unwrap_or_else(|e| err_json(&e));
    to_jstring(&mut env, out)
}

// keep Read import used on all feature combos
#[allow(dead_code)]
fn _unused(mut r: impl Read) -> usize {
    let mut b = [0u8; 1];
    r.read(&mut b).unwrap_or(0)
}
