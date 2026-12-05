use serde::{Deserialize, Serialize};

const MAX_AMOUNT: u64 = 999_999_999_999_999_999;

#[derive(Clone, Copy, Deserialize, Serialize)]
pub enum PaperProfile {
  #[serde(rename = "58mm")]
  Narrow,
  #[serde(rename = "80mm")]
  Wide,
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ReceiptConfig {
  version: u32,
  paper_profile: PaperProfile,
  header: String,
  footer: String,
  show_sku: bool,
  show_barcode: bool,
  show_customer: bool,
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(untagged)]
pub enum ReceiptNumber {
  Number(u64),
  Text(String),
}

impl From<u64> for ReceiptNumber {
  fn from(value: u64) -> Self {
    Self::Number(value)
  }
}

impl ReceiptNumber {
  fn minor(&self) -> Result<u64, String> {
    match self {
      Self::Number(value) => Ok(*value),
      Self::Text(value) if !value.is_empty() && value.bytes().all(|b| b.is_ascii_digit()) => value
        .parse()
        .map_err(|_| "Receipt amount is too large.".into()),
      _ => Err("Receipt amounts must be non-negative integer minor units.".into()),
    }
  }

  fn quantity(&self) -> Result<(u64, String), String> {
    match self {
      Self::Number(value) => Ok((
        value
          .checked_mul(100)
          .ok_or("Receipt quantity is too large.")?,
        value.to_string(),
      )),
      Self::Text(value) => {
        let (whole, fraction) = value.split_once('.').unwrap_or((value, ""));
        if whole.is_empty()
          || fraction.len() > 2
          || !whole
            .bytes()
            .chain(fraction.bytes())
            .all(|b| b.is_ascii_digit())
        {
          return Err(
            "Receipt quantity must be a non-negative decimal with at most two places.".into(),
          );
        }
        let whole: u64 = whole
          .parse()
          .map_err(|_| "Receipt quantity is too large.")?;
        let fraction: u64 = format!("{fraction:0<2}")
          .parse()
          .map_err(|_| "Invalid quantity.")?;
        let scaled = whole
          .checked_mul(100)
          .and_then(|v| v.checked_add(fraction))
          .ok_or("Receipt quantity is too large.")?;
        let label = if fraction == 0 {
          whole.to_string()
        } else {
          format!("{whole}.{fraction:02}")
            .trim_end_matches('0')
            .to_string()
        };
        Ok((scaled, label))
      }
    }
  }
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ReceiptItem {
  name: String,
  sku: Option<String>,
  barcode: Option<String>,
  quantity: ReceiptNumber,
  unit_price_minor: ReceiptNumber,
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct ReceiptData {
  invoice_number: String,
  issued_at: String,
  currency: String,
  customer: Option<String>,
  items: Vec<ReceiptItem>,
  discount_minor: ReceiptNumber,
  tax_minor: ReceiptNumber,
  paid_minor: ReceiptNumber,
  pub is_copy: bool,
  #[serde(default)]
  pub fbr_invoice_number: Option<String>,
  #[serde(default)]
  pub fbr_status: Option<String>,
  #[serde(default)]
  pub is_provisional: Option<bool>,
  #[serde(default)]
  pub pos_strn: Option<String>,
  #[serde(default)]
  pub qr_code_data: Option<String>,
}

#[derive(Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ReceiptLayout {
  version: u32,
  pub paper_width_mm: u32,
  columns: usize,
  pub lines: Vec<String>,
  /// FBR logo and QR code, printed before `lines[image.before_line]`.
  #[serde(default)]
  pub image: Option<ReceiptImage>,
}

/// A 1-bit raster the full printable width of the paper.
#[derive(Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ReceiptImage {
  pub before_line: usize,
  pub width_dots: u32,
  pub height_dots: u32,
  /// Monochrome BMP for on-screen previews.
  pub data_url: String,
  /// Rows of packed pixels, most significant bit first, 1 = black. Not stored with the layout.
  #[serde(skip)]
  pub raster: Vec<u8>,
}

/// Official FBR Digital Invoicing logo, 176 x 176 dots, packed 1-bit (see assets/README.md).
const FBR_LOGO: &[u8] = include_bytes!("../assets/fbr-di-logo-176.bin");
const FBR_LOGO_DOTS: u32 = 176;
/// DI API v1.12 section 6: QR version 2.0 (25 x 25 modules) printed at 1.0 x 1.0 inch. At a
/// thermal printer's 203 dpi, 8 dots per module gives 200 dots, about one inch.
const QR_MODULE_DOTS: u32 = 8;
const QR_VERSION: i16 = 2;

struct Bitmap {
  width: u32,
  height: u32,
  bytes_per_row: usize,
  bits: Vec<u8>,
}

impl Bitmap {
  fn new(width: u32, height: u32) -> Self {
    let bytes_per_row = width.div_ceil(8) as usize;
    Self {
      width,
      height,
      bytes_per_row,
      bits: vec![0; bytes_per_row * height as usize],
    }
  }

  fn set(&mut self, x: u32, y: u32) {
    if x < self.width && y < self.height {
      self.bits[y as usize * self.bytes_per_row + (x / 8) as usize] |= 0x80 >> (x % 8);
    }
  }

  fn draw_logo(&mut self, left: u32, top: u32) {
    let row_bytes = FBR_LOGO_DOTS.div_ceil(8) as usize;
    for y in 0..FBR_LOGO_DOTS {
      for x in 0..FBR_LOGO_DOTS {
        let byte = FBR_LOGO[y as usize * row_bytes + (x / 8) as usize];
        if byte & (0x80 >> (x % 8)) != 0 {
          self.set(left + x, top + y);
        }
      }
    }
  }

  fn draw_qr(&mut self, code: &qrcode::QrCode, left: u32, top: u32, module: u32) {
    let width = code.width() as u32;
    for (index, color) in code.to_colors().iter().enumerate() {
      if *color == qrcode::Color::Dark {
        let (mx, my) = (index as u32 % width, index as u32 / width);
        for dy in 0..module {
          for dx in 0..module {
            self.set(left + mx * module + dx, top + my * module + dy);
          }
        }
      }
    }
  }

  /// 1-bit BMP (bottom-up rows padded to 4 bytes) as a data URL.
  fn bmp_data_url(&self) -> String {
    use base64::Engine;
    let row = self.bytes_per_row.div_ceil(4) * 4;
    let pixels = row * self.height as usize;
    let offset = 14 + 40 + 8;
    let mut bmp = Vec::with_capacity(offset + pixels);
    bmp.extend_from_slice(b"BM");
    bmp.extend_from_slice(&((offset + pixels) as u32).to_le_bytes());
    bmp.extend_from_slice(&[0; 4]);
    bmp.extend_from_slice(&(offset as u32).to_le_bytes());
    bmp.extend_from_slice(&40_u32.to_le_bytes());
    bmp.extend_from_slice(&(self.width as i32).to_le_bytes());
    bmp.extend_from_slice(&(self.height as i32).to_le_bytes());
    bmp.extend_from_slice(&1_u16.to_le_bytes());
    bmp.extend_from_slice(&1_u16.to_le_bytes());
    bmp.extend_from_slice(&[0; 4]);
    bmp.extend_from_slice(&(pixels as u32).to_le_bytes());
    bmp.extend_from_slice(&[0; 16]);
    // Palette: index 0 white, index 1 black.
    bmp.extend_from_slice(&[0xff, 0xff, 0xff, 0, 0, 0, 0, 0]);
    for y in (0..self.height as usize).rev() {
      let start = y * self.bytes_per_row;
      bmp.extend_from_slice(&self.bits[start..start + self.bytes_per_row]);
      bmp.extend(std::iter::repeat_n(0, row - self.bytes_per_row));
    }
    format!(
      "data:image/bmp;base64,{}",
      base64::engine::general_purpose::STANDARD.encode(bmp)
    )
  }
}

fn qr_code(data: &str) -> Result<qrcode::QrCode, String> {
  qrcode::QrCode::with_version(data, qrcode::Version::Normal(QR_VERSION), qrcode::EcLevel::M)
    // Longer than version 2 holds: use the smallest version that fits rather than print nothing.
    .or_else(|_| qrcode::QrCode::with_error_correction_level(data, qrcode::EcLevel::M))
    .map_err(|error| format!("FBR QR code could not be built: {error}"))
}

/// The FBR Digital Invoicing logo beside (or, on narrow paper, above) the invoice QR code.
fn fbr_image(qr_data: &str, paper_dots: u32, before_line: usize) -> Result<ReceiptImage, String> {
  let code = qr_code(qr_data)?;
  let modules = code.width() as u32;
  let module = if modules <= 25 { QR_MODULE_DOTS } else { (200 / modules).max(2) };
  let qr_dots = modules * module;
  // Side by side needs room for a quiet zone of at least 4 modules on each side of the QR.
  let gap = 4 * module;
  let mut bitmap;
  if FBR_LOGO_DOTS + gap + qr_dots + gap <= paper_dots {
    let height = FBR_LOGO_DOTS.max(qr_dots) + 2 * gap;
    bitmap = Bitmap::new(paper_dots, height);
    let left = (paper_dots - (FBR_LOGO_DOTS + gap + qr_dots)) / 2;
    bitmap.draw_logo(left, (height - FBR_LOGO_DOTS) / 2);
    bitmap.draw_qr(&code, left + FBR_LOGO_DOTS + gap, (height - qr_dots) / 2, module);
  } else {
    let height = FBR_LOGO_DOTS + qr_dots + 3 * gap;
    bitmap = Bitmap::new(paper_dots, height);
    bitmap.draw_logo((paper_dots - FBR_LOGO_DOTS) / 2, gap);
    bitmap.draw_qr(&code, (paper_dots - qr_dots) / 2, FBR_LOGO_DOTS + 2 * gap, module);
  }
  Ok(ReceiptImage {
    before_line,
    width_dots: bitmap.width,
    height_dots: bitmap.height,
    data_url: bitmap.bmp_data_url(),
    raster: bitmap.bits,
  })
}

fn validate_text(value: &str, label: &str, max: usize, multiline: bool) -> Result<(), String> {
  if value.len() > max
    || !value
      .bytes()
      .all(|byte| (b' '..=b'~').contains(&byte) || (multiline && byte == b'\n'))
  {
    return Err(format!(
      "{label} must use printable ASCII{} and contain at most {max} bytes.",
      if multiline { " or line breaks" } else { "" }
    ));
  }
  Ok(())
}

fn required_text(value: &str, label: &str, max: usize) -> Result<(), String> {
  validate_text(value, label, max, false)?;
  if value.trim().is_empty() {
    return Err(format!("{label} must not be empty."));
  }
  Ok(())
}

fn amount(value: u64) -> String {
  format!("{}.{:02}", value / 100, value % 100)
}

fn wrap(value: &str, columns: usize) -> Vec<String> {
  let mut lines = Vec::new();
  for paragraph in value.split('\n') {
    let mut line = String::new();
    for word in paragraph.split_ascii_whitespace() {
      if !line.is_empty() && line.len() + 1 + word.len() > columns {
        lines.push(std::mem::take(&mut line));
      }
      let mut rest = word;
      while rest.len() > columns {
        lines.push(rest[..columns].to_string());
        rest = &rest[columns..];
      }
      if !line.is_empty() {
        line.push(' ');
      }
      line.push_str(rest);
    }
    if !line.is_empty() || paragraph.trim().is_empty() {
      lines.push(line);
    }
  }
  lines
}

fn pair(lines: &mut Vec<String>, left: &str, right: &str, columns: usize) {
  if left.len() + right.len() < columns {
    lines.push(format!(
      "{left}{}{right}",
      " ".repeat(columns - left.len() - right.len())
    ));
  } else {
    lines.extend(wrap(left, columns));
    for line in wrap(right, columns) {
      lines.push(format!("{line:>columns$}"));
    }
  }
}

pub fn validate_config(config: &ReceiptConfig) -> Result<(), String> {
  if config.version != 1 {
    return Err("Unsupported receipt configuration version.".into());
  }
  validate_text(&config.header, "Header", 1000, true)?;
  validate_text(&config.footer, "Footer", 1000, true)?;
  Ok(())
}

pub fn render(data: &ReceiptData, config: &ReceiptConfig) -> Result<ReceiptLayout, String> {
  validate_config(config)?;
  required_text(&data.invoice_number, "Invoice number", 100)?;
  required_text(&data.issued_at, "Issue date", 100)?;
  if data.currency.len() != 3 || !data.currency.bytes().all(|byte| byte.is_ascii_uppercase()) {
    return Err("Currency must be a three-letter uppercase code.".into());
  }
  if let Some(customer) = &data.customer {
    required_text(customer, "Customer", 255)?;
  }
  if data.items.is_empty() || data.items.len() > 200 {
    return Err("Receipt must contain between 1 and 200 items.".into());
  }
  let mut subtotal = 0_u64;
  let mut priced_items = Vec::new();
  for item in &data.items {
    required_text(&item.name, "Product name", 255)?;
    for (value, label) in [(&item.sku, "SKU"), (&item.barcode, "Barcode")] {
      if let Some(value) = value {
        validate_text(value, label, 255, false)?;
      }
    }
    let (quantity, label) = item.quantity.quantity()?;
    let price = item.unit_price_minor.minor()?;
    if quantity == 0 || price > MAX_AMOUNT {
      return Err("Item quantity or price is outside the supported range.".into());
    }
    let line = (u128::from(price) * u128::from(quantity) + 50) / 100;
    let line = u64::try_from(line).map_err(|_| "Receipt line exceeds the supported range.")?;
    subtotal = subtotal
      .checked_add(line)
      .filter(|total| *total <= MAX_AMOUNT)
      .ok_or("Receipt subtotal exceeds the supported range.")?;
    priced_items.push((label, price, line));
  }
  let discount = data.discount_minor.minor()?;
  let tax = data.tax_minor.minor()?;
  let paid = data.paid_minor.minor()?;
  // Shelf prices include sales tax: the customer pays subtotal - discount, and `tax` is the part
  // of that which is sales tax.
  if discount > subtotal || paid > MAX_AMOUNT {
    return Err("Discount, tax, or payment is outside the supported range.".into());
  }
  let total = subtotal - discount;
  if tax > total {
    return Err("Discount, tax, or payment is outside the supported range.".into());
  }
  // These are explicit text/font profiles, not a claim about every physical printer.
  let (paper_width_mm, columns, paper_dots) = match config.paper_profile {
    PaperProfile::Narrow => (58, 32, 384),
    PaperProfile::Wide => (80, 48, 576),
  };
  let mut lines = Vec::new();
  if !config.header.is_empty() {
    for line in wrap(&config.header, columns) {
      lines.push(format!("{}{line}", " ".repeat((columns - line.len()) / 2)));
    }
  }
  if data.is_copy {
    lines.push("COPY".into());
  }
  lines.extend(wrap(&format!("Invoice: {}", data.invoice_number), columns));
  lines.extend(wrap(&format!("Date: {}", data.issued_at), columns));
  if config.show_customer {
    if let Some(customer) = &data.customer {
      lines.extend(wrap(&format!("Customer: {customer}"), columns));
    }
  }
  let separator = "-".repeat(columns);
  lines.push(separator.clone());
  for (item, (quantity, price, line)) in data.items.iter().zip(priced_items) {
    lines.extend(wrap(&item.name, columns));
    if config.show_sku {
      if let Some(sku) = &item.sku {
        lines.extend(wrap(&format!("SKU: {sku}"), columns));
      }
    }
    if config.show_barcode {
      if let Some(barcode) = &item.barcode {
        lines.extend(wrap(&format!("Barcode: {barcode}"), columns));
      }
    }
    pair(
      &mut lines,
      &format!("{quantity} x {}", amount(price)),
      &amount(line),
      columns,
    );
  }
  lines.push(separator);
  for (label, value) in [
    ("Subtotal", subtotal),
    ("Discount", discount),
    ("TOTAL", total),
    ("Incl. sales tax", tax),
    ("Paid", paid),
  ] {
    pair(
      &mut lines,
      label,
      &format!("{} {}", data.currency, amount(value)),
      columns,
    );
  }
  let (label, balance) = if paid > total {
    ("Change", paid - total)
  } else {
    ("Outstanding", total - paid)
  };
  pair(
    &mut lines,
    label,
    &format!("{} {}", data.currency, amount(balance)),
    columns,
  );
  let mut image = None;
  if let Some(status) = &data.fbr_status {
    required_text(status, "FBR status", 100)?;
    lines.push("-".repeat(columns));
    let center = |lines: &mut Vec<String>, text: &str| {
      for line in wrap(text, columns) {
        lines.push(format!("{}{line}", " ".repeat(columns.saturating_sub(line.len()) / 2)));
      }
    };
    match (&data.fbr_invoice_number, data.is_provisional.unwrap_or(true)) {
      (Some(number), false) => {
        required_text(number, "FBR invoice number", 100)?;
        center(&mut lines, "FBR Digital Invoice");
        center(&mut lines, "FBR Invoice No:");
        center(&mut lines, number);
        let qr = data.qr_code_data.as_deref().unwrap_or(number);
        required_text(qr, "FBR QR data", 200)?;
        image = Some(fbr_image(qr, paper_dots, lines.len())?);
      }
      _ => {
        center(&mut lines, "*** PROVISIONAL INVOICE ***");
        center(&mut lines, "Not yet verified by FBR");
        center(&mut lines, &format!("FBR status: {status}"));
      }
    }
    if let Some(strn) = &data.pos_strn {
      lines.extend(wrap(&format!("STRN: {strn}"), columns));
    }
  }
  if !config.footer.is_empty() {
    lines.push(String::new());
    lines.extend(wrap(&config.footer, columns));
  }
  Ok(ReceiptLayout {
    version: 1,
    paper_width_mm,
    columns,
    lines,
    image,
  })
}

#[cfg(debug_assertions)]
#[tauri::command]
pub fn receipt_preview(data: ReceiptData, config: ReceiptConfig) -> Result<ReceiptLayout, String> {
  render(&data, &config)
}

#[cfg(test)]
mod tests {
  use super::*;

  fn fixture() -> (ReceiptData, ReceiptConfig) {
    (
      ReceiptData {
        invoice_number: "SAMPLE-001".into(),
        issued_at: "2026-10-14 15:00".into(),
        currency: "PKR".into(),
        customer: Some("Sample customer".into()),
        items: vec![ReceiptItem {
          name: "A very long product name that must wrap across receipt lines".into(),
          sku: Some("SKU-1".into()),
          barcode: Some("036000291452".into()),
          quantity: 2.into(),
          unit_price_minor: 12550.into(),
        }],
        discount_minor: 1000.into(),
        tax_minor: 500.into(),
        paid_minor: 10000.into(),
        is_copy: false,
        fbr_invoice_number: None,
        fbr_status: None,
        is_provisional: None,
        pos_strn: None,
        qr_code_data: None,
      },
      ReceiptConfig {
        version: 1,
        paper_profile: PaperProfile::Narrow,
        header: "Sample Store".into(),
        footer: "Thank you\nVisit again".into(),
        show_sku: false,
        show_barcode: true,
        show_customer: false,
      },
    )
  }

  #[test]
  fn profiles_wrap_and_format_totals_without_float_rounding() {
    let (data, mut config) = fixture();
    for (profile, width, columns) in [(PaperProfile::Narrow, 58, 32), (PaperProfile::Wide, 80, 48)]
    {
      config.paper_profile = profile;
      let layout = render(&data, &config).unwrap();
      assert_eq!((layout.paper_width_mm, layout.columns), (width, columns));
      assert!(layout.lines.iter().all(|line| line.len() <= columns));
      let text = layout.lines.join("\n");
      assert!(text.contains("036000291452"));
      assert!(!text.contains("SKU-1"));
      assert!(!text.contains("Sample customer"));
      // 2 x 125.50 - 10.00 discount; the 5.00 tax is already inside it.
      assert!(text.contains("PKR 241.00"));
      assert!(text.contains("PKR 141.00"));
      assert!(text.contains("Incl. sales tax"));
      assert!(text.contains("2 x 125.50"));
    }
  }

  #[test]
  fn optional_fields_copy_and_change() {
    let (mut data, mut config) = fixture();
    config.show_sku = true;
    config.show_customer = true;
    config.show_barcode = false;
    data.is_copy = true;
    data.paid_minor = 30000.into();
    let text = render(&data, &config).unwrap().lines.join("\n");
    for value in ["COPY", "SKU-1", "Sample customer", "Change", "PKR 59.00"] {
      assert!(text.contains(value));
    }
    assert!(!text.contains("036000291452"));
  }

  #[test]
  fn splits_unbroken_names_and_large_amounts_within_exact_width() {
    let (mut data, config) = fixture();
    data.items[0].name = "A".repeat(255);
    data.items[0].unit_price_minor = (MAX_AMOUNT / 2).into();
    let layout = render(&data, &config).unwrap();
    assert!(layout.lines.iter().all(|line| line.len() <= 32));
    assert!(layout.lines.join("\n").contains("9999999999999999.98"));
  }

  #[test]
  fn rejects_invalid_text_versions_and_amounts() {
    let (mut data, mut config) = fixture();
    config.version = 2;
    assert!(render(&data, &config).is_err());
    config.version = 1;
    config.header = "Non ASCII: \u{0627}".into();
    assert!(render(&data, &config).is_err());
    config.header.clear();
    data.items[0].quantity = 0.into();
    assert!(render(&data, &config).is_err());
    data.items[0].quantity = 2.into();
    data.items[0].unit_price_minor = MAX_AMOUNT.into();
    assert!(render(&data, &config).is_err());
    data.items[0].unit_price_minor = 100.into();
    assert!(render(&data, &config).is_err()); // Discount exceeds subtotal.
    data.discount_minor = 0.into();
    data.items[0].name = "control\tcharacter".into();
    assert!(render(&data, &config).is_err());
  }

  #[test]
  fn decimal_string_snapshots_preserve_fractional_quantities_and_large_minor_units() {
    let (mut data, config) = fixture();
    data.items[0].quantity = ReceiptNumber::Text("1.50".into());
    data.items[0].unit_price_minor = ReceiptNumber::Text("12550".into());
    data.discount_minor = ReceiptNumber::Text("825".into());
    data.tax_minor = ReceiptNumber::Text("500".into());
    data.paid_minor = ReceiptNumber::Text("10000".into());
    let text = render(&data, &config).unwrap().lines.join("\n");
    for value in ["1.5 x 125.50", "PKR 188.25", "PKR 180.00", "PKR 80.00"] {
      assert!(text.contains(value), "{text}");
    }
    data.items[0].quantity = ReceiptNumber::Text("1.00".into());
    data.items[0].unit_price_minor = ReceiptNumber::Text(MAX_AMOUNT.to_string());
    data.discount_minor = 0.into();
    data.tax_minor = 0.into();
    assert!(render(&data, &config)
      .unwrap()
      .lines
      .join("\n")
      .contains("9999999999999999.99"));
    data.items[0].quantity = ReceiptNumber::Text("1.001".into());
    assert!(render(&data, &config).is_err());
    data.items[0].quantity = ReceiptNumber::Text("-1.00".into());
    assert!(render(&data, &config).is_err());
  }

  #[cfg(debug_assertions)]
  #[test]
  fn native_preview_command_serializes_layout_and_rejects_invalid_config() {
    use tauri::test::{get_ipc_response, mock_builder, mock_context, noop_assets, INVOKE_KEY};

    let app = mock_builder()
      .invoke_handler(tauri::generate_handler![receipt_preview])
      .build(mock_context(noop_assets()))
      .unwrap();
    let window = tauri::WebviewWindowBuilder::new(&app, "main", Default::default())
      .build()
      .unwrap();
    let invoke = |args: serde_json::Value| {
      get_ipc_response(
        &window,
        tauri::webview::InvokeRequest {
          cmd: "receipt_preview".into(),
          callback: tauri::ipc::CallbackFn(0),
          error: tauri::ipc::CallbackFn(1),
          url: "tauri://localhost".parse().unwrap(),
          body: tauri::ipc::InvokeBody::Json(args),
          headers: Default::default(),
          invoke_key: INVOKE_KEY.into(),
        },
      )
    };
    let mut args = serde_json::json!({
      "data": {
        "invoiceNumber": "SAMPLE-001", "issuedAt": "2026-10-14", "currency": "PKR",
        "customer": null, "items": [{
          "name": "Tea", "sku": null, "barcode": "001", "quantity": 2, "unitPriceMinor": 12550
        }],
        "discountMinor": 1000, "taxMinor": 500, "paidMinor": 10000, "isCopy": false
      },
      "config": {
        "version": 1, "paperProfile": "80mm", "header": "Store", "footer": "",
        "showSku": false, "showBarcode": true, "showCustomer": false
      }
    });
    let layout = invoke(args.clone())
      .unwrap()
      .deserialize::<serde_json::Value>()
      .unwrap();
    assert_eq!(layout["paperWidthMm"], 80);
    assert_eq!(layout["columns"], 48);
    assert!(layout["lines"]
      .as_array()
      .unwrap()
      .iter()
      .any(|line| { line.as_str().unwrap().contains("PKR 241.00") }));
    args["config"]["version"] = serde_json::json!(2);
    assert!(invoke(args).is_err());
  }

  #[test]
  fn accepted_invoice_prints_fbr_number_logo_and_one_inch_version_2_qr() {
    let (mut data, mut config) = fixture();
    data.fbr_status = Some("Accepted".into());
    data.is_provisional = Some(false);
    data.fbr_invoice_number = Some("7000007DI1747119701593".into());

    for (profile, dots) in [(PaperProfile::Narrow, 384), (PaperProfile::Wide, 576)] {
      config.paper_profile = profile;
      let layout = render(&data, &config).unwrap();
      let text = layout.lines.join("\n");
      assert!(text.contains("FBR Invoice No:"), "{text}");
      assert!(!text.contains("PROVISIONAL"));
      let image = layout.image.as_ref().expect("FBR logo and QR");
      assert_eq!(image.width_dots, dots);
      assert_eq!(image.raster.len(), (dots / 8 * image.height_dots) as usize);
      assert!(image.data_url.starts_with("data:image/bmp;base64,"));
      assert_eq!(layout.lines[image.before_line - 1].trim(), "7000007DI1747119701593");
    }
    let code = qr_code("7000007DI1747119701593").unwrap();
    assert_eq!(code.version(), qrcode::Version::Normal(2));
    assert_eq!(code.width() as u32 * QR_MODULE_DOTS, 200);
  }

  #[test]
  fn unaccepted_invoice_is_marked_provisional_without_a_qr() {
    let (mut data, config) = fixture();
    data.fbr_status = Some("Pending".into());
    data.is_provisional = Some(true);

    let layout = render(&data, &config).unwrap();
    let text = layout.lines.join("\n");
    assert!(text.contains("PROVISIONAL INVOICE"), "{text}");
    assert!(text.contains("Not yet verified by FBR"));
    assert!(text.contains("FBR status: Pending"));
    assert!(layout.image.is_none());
    assert!(!text.contains("FBR Invoice No"));
  }

  #[test]
  fn sales_without_fbr_reporting_have_no_fbr_section() {
    let (data, config) = fixture();
    let layout = render(&data, &config).unwrap();
    assert!(layout.image.is_none());
    assert!(!layout.lines.join("\n").contains("FBR"));
  }
}
