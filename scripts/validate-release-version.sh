#!/usr/bin/env bash
set -euo pipefail

read_property() {
  local file="$1"
  local key="$2"
  local value

  if ! value="$(awk -F= -v wanted="$key" '
    $1 == wanted {
      count++
      value = substr($0, index($0, "=") + 1)
    }
    END {
      if (count == 1) printf "%s", value
      else exit 1
    }
  ' "$file")"; then
    printf 'ERROR: %s must appear exactly once in %s.\n' "$key" "$file" >&2
    return 1
  fi

  if [[ -z "$value" ]]; then
    printf 'ERROR: %s must not be empty in %s.\n' "$key" "$file" >&2
    return 1
  fi

  printf '%s' "$value"
}

is_valid_india_date() {
  local value="$1"
  local normalized

  [[ "$value" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || return 1
  normalized="$(TZ=Asia/Kolkata date --date="$value 12:00:00" +%F 2>/dev/null)" || return 1
  [[ "$normalized" == "$value" ]]
}

validate_file() {
  local file="$1"
  local today_india="$2"
  local version_code version_name release_date last_code last_date reserved_code reserved_date
  local release_year last_year reserved_year today_year expected_prefix actual_prefix sequence
  local expected_name last_prefix last_sequence reserved_prefix reserved_sequence next_sequence expected_sequence

  if [[ ! -f "$file" ]]; then
    printf 'ERROR: Version properties file not found: %s\n' "$file" >&2
    return 1
  fi

  version_code="$(read_property "$file" VERSION_CODE)" || return 1
  version_name="$(read_property "$file" VERSION_NAME)" || return 1
  release_date="$(read_property "$file" RELEASE_DATE)" || return 1
  last_code="$(read_property "$file" LAST_DISTRIBUTED_VERSION_CODE)" || return 1
  last_date="$(read_property "$file" LAST_DISTRIBUTED_RELEASE_DATE)" || return 1
  reserved_code="$(read_property "$file" LAST_RESERVED_VERSION_CODE)" || return 1
  reserved_date="$(read_property "$file" LAST_RESERVED_RELEASE_DATE)" || return 1

  if [[ ! "$version_code" =~ ^[0-9]{9}$ ]]; then
    printf 'ERROR: VERSION_CODE must contain exactly nine digits (YYMMDDNNN).\n' >&2
    return 1
  fi
  if [[ ! "$last_code" =~ ^[0-9]{9}$ ]]; then
    printf 'ERROR: LAST_DISTRIBUTED_VERSION_CODE must contain exactly nine digits.\n' >&2
    return 1
  fi
  if [[ ! "$reserved_code" =~ ^[0-9]{9}$ ]]; then
    printf 'ERROR: LAST_RESERVED_VERSION_CODE must contain exactly nine digits.\n' >&2
    return 1
  fi
  if (( 10#$version_code > 2100000000 || 10#$last_code > 2100000000 || 10#$reserved_code > 2100000000 )); then
    printf 'ERROR: A version code exceeds Android maximum 2100000000.\n' >&2
    return 1
  fi

  if ! is_valid_india_date "$release_date"; then
    printf 'ERROR: RELEASE_DATE is not a valid YYYY-MM-DD calendar date.\n' >&2
    return 1
  fi
  if ! is_valid_india_date "$last_date"; then
    printf 'ERROR: LAST_DISTRIBUTED_RELEASE_DATE is not a valid YYYY-MM-DD calendar date.\n' >&2
    return 1
  fi
  if ! is_valid_india_date "$reserved_date"; then
    printf 'ERROR: LAST_RESERVED_RELEASE_DATE is not a valid YYYY-MM-DD calendar date.\n' >&2
    return 1
  fi

  release_year="$(printf '%s' "$release_date" | cut -c1-4)"
  last_year="$(printf '%s' "$last_date" | cut -c1-4)"
  reserved_year="$(printf '%s' "$reserved_date" | cut -c1-4)"
  if (( 10#$release_year < 2000 || 10#$last_year < 2000 || 10#$reserved_year < 2000 || 10#$release_year >= 2100 || 10#$last_year >= 2100 || 10#$reserved_year >= 2100 )); then
    printf 'ERROR: The YY date prefix supports only years 2000–2099; a reviewed version-code migration is required before 2100.\n' >&2
    return 1
  fi

  if ! is_valid_india_date "$today_india"; then
    printf 'ERROR: Internal Asia/Kolkata date is invalid: %s\n' "$today_india" >&2
    return 1
  fi
  today_year="$(printf '%s' "$today_india" | cut -c1-4)"
  if (( 10#$today_year < 2000 || 10#$today_year >= 2100 )); then
    printf 'ERROR: The YY version-code format is unsupported at or after the 2100 rollover.\n' >&2
    return 1
  fi
  if [[ "$release_date" > "$today_india" ]]; then
    printf 'ERROR: RELEASE_DATE %s is in the future in Asia/Kolkata (today is %s).\n' "$release_date" "$today_india" >&2
    return 1
  fi
  if [[ "$release_date" < "$last_date" ]]; then
    printf 'ERROR: RELEASE_DATE cannot be earlier than LAST_DISTRIBUTED_RELEASE_DATE.\n' >&2
    return 1
  fi
  if (( 10#$reserved_code < 10#$last_code )); then
    printf 'ERROR: LAST_RESERVED_VERSION_CODE cannot be lower than LAST_DISTRIBUTED_VERSION_CODE.\n' >&2
    return 1
  fi
  if [[ "$reserved_code" == "$last_code" && "$reserved_date" != "$last_date" ]]; then
    printf 'ERROR: When no unpublished candidate is reserved, reserved and distributed dates must match.\n' >&2
    return 1
  fi
  if [[ "$reserved_code" != "$last_code" && "$reserved_date" < "$last_date" ]]; then
    printf 'ERROR: LAST_RESERVED_RELEASE_DATE cannot precede LAST_DISTRIBUTED_RELEASE_DATE.\n' >&2
    return 1
  fi
  if [[ "$release_date" < "$reserved_date" ]]; then
    printf 'ERROR: RELEASE_DATE cannot be earlier than LAST_RESERVED_RELEASE_DATE.\n' >&2
    return 1
  fi

  expected_prefix="$(TZ=Asia/Kolkata date --date="$release_date 12:00:00" +%y%m%d)"
  actual_prefix="$(printf '%s' "$version_code" | cut -c1-6)"
  sequence="$(printf '%s' "$version_code" | cut -c7-9)"
  if [[ "$actual_prefix" != "$expected_prefix" ]]; then
    printf 'ERROR: VERSION_CODE date prefix %s does not match RELEASE_DATE prefix %s.\n' "$actual_prefix" "$expected_prefix" >&2
    return 1
  fi
  if (( 10#$sequence < 1 || 10#$sequence > 999 )); then
    printf 'ERROR: The daily release sequence must be between 001 and 999.\n' >&2
    return 1
  fi

  expected_name="$(printf '%s' "$release_date" | tr '-' '.')"
  expected_name="$expected_name.$sequence"
  if [[ "$version_name" != "$expected_name" ]]; then
    printf 'ERROR: VERSION_NAME must be %s for this candidate.\n' "$expected_name" >&2
    return 1
  fi

  if (( 10#$version_code <= 10#$last_code )); then
    printf 'ERROR: VERSION_CODE must be strictly greater than LAST_DISTRIBUTED_VERSION_CODE.\n' >&2
    return 1
  fi
  if (( 10#$version_code <= 10#$reserved_code )); then
    printf 'ERROR: VERSION_CODE must be strictly greater than LAST_RESERVED_VERSION_CODE.\n' >&2
    return 1
  fi

  # The exact 15 November 2026 production APK is a historical exception:
  # its displayed release date is 2026-11-15, while its legacy version-code
  # date prefix is 261110. Treat its suffix as sequence 001 for same-day
  # sequencing, but do not rewrite or revalidate that APK's version name.
  if [[ "$reserved_code" == "261110001" && "$reserved_date" == "2026-11-15" ]]; then
    reserved_sequence="001"
  else
    reserved_prefix="$(TZ=Asia/Kolkata date --date="$reserved_date 12:00:00" +%y%m%d)"
    if [[ "$(printf '%s' "$reserved_code" | cut -c1-6)" != "$reserved_prefix" ]]; then
      printf 'ERROR: Reserved high-water mark date does not match its YYMMDD version-code prefix.\n' >&2
      return 1
    fi
    reserved_sequence="$(printf '%s' "$reserved_code" | cut -c7-9)"
    if (( 10#$reserved_sequence < 1 || 10#$reserved_sequence > 999 )); then
      printf 'ERROR: Reserved high-water mark has an invalid release sequence.\n' >&2
      return 1
    fi
  fi

  if [[ "$release_date" == "$reserved_date" ]]; then
    next_sequence=$((10#$reserved_sequence + 1))
    if (( next_sequence > 999 )); then
      printf 'ERROR: All 999 daily release numbers have been used; choose a later Asia/Kolkata release date.\n' >&2
      return 1
    fi
    printf -v expected_sequence '%03d' "$next_sequence"
  else
    expected_sequence="001"
  fi

  if [[ "$sequence" != "$expected_sequence" ]]; then
    printf 'ERROR: The next valid sequence for %s is %s, not %s.\n' "$release_date" "$expected_sequence" "$sequence" >&2
    return 1
  fi

  printf 'Ride Boss release metadata is valid: %s (%s), after distributed %s (%s) and reserved %s (%s), Asia/Kolkata.\n' \
    "$version_name" "$version_code" "$last_code" "$last_date" "$reserved_code" "$reserved_date"
}

write_fixture() {
  local file="$1"
  local code="$2"
  local name="$3"
  local date="$4"
  local last_code="$5"
  local last_date="$6"

  cat > "$file" <<EOF
VERSION_CODE=$code
VERSION_NAME=$name
RELEASE_DATE=$date
LAST_DISTRIBUTED_VERSION_CODE=$last_code
LAST_DISTRIBUTED_RELEASE_DATE=$last_date
LAST_RESERVED_VERSION_CODE=$last_code
LAST_RESERVED_RELEASE_DATE=$last_date
EOF
}

run_self_tests() {
  local temp_dir file actual expected label today
  local tests_run=0
  local tests_failed=0

  temp_dir="$(mktemp -d)"
  file="$temp_dir/release-version.properties"

  expect_result() {
    label="$1"
    expected="$2"
    today="$3"
    if validate_file "$file" "$today" >/dev/null 2>&1; then
      actual="pass"
    else
      actual="fail"
    fi
    tests_run=$((tests_run + 1))
    if [[ "$actual" == "$expected" ]]; then
      printf 'PASS: %s\n' "$label"
    else
      printf 'FAIL: %s (expected %s, got %s)\n' "$label" "$expected" "$actual" >&2
      tests_failed=$((tests_failed + 1))
    fi
  }

  write_fixture "$file" 261120001 2026.11.20.001 2026-11-20 261110001 2026-11-15
  expect_result "first release after historical baseline" pass 2026-11-20

  write_fixture "$file" 261120001 2026.11.20.001 2026-11-20 261110001 2026-11-15
  expect_result "rebuild of unpublished candidate retains its number" pass 2026-11-21

  write_fixture "$file" 261120002 2026.11.20.002 2026-11-20 261120001 2026-11-20
  expect_result "second release on the same day" pass 2026-11-20

  write_fixture "$file" 261226002 2026.12.26.002 2026-12-26 261204001 2026-12-04
  sed -i 's/^LAST_RESERVED_VERSION_CODE=.*/LAST_RESERVED_VERSION_CODE=261226001/' "$file"
  sed -i 's/^LAST_RESERVED_RELEASE_DATE=.*/LAST_RESERVED_RELEASE_DATE=2026-12-26/' "$file"
  expect_result "new candidate advances after a previously built but unpublished candidate" pass 2026-12-26

  write_fixture "$file" 261226003 2026.12.26.003 2026-12-26 261204001 2026-12-04
  sed -i 's/^LAST_RESERVED_VERSION_CODE=.*/LAST_RESERVED_VERSION_CODE=261226001/' "$file"
  sed -i 's/^LAST_RESERVED_RELEASE_DATE=.*/LAST_RESERVED_RELEASE_DATE=2026-12-26/' "$file"
  expect_result "sequence cannot skip after a reserved candidate" fail 2026-12-26

  write_fixture "$file" 261121001 2026.11.21.001 2026-11-21 261120003 2026-11-20
  expect_result "first release on the next day" pass 2026-11-21

  write_fixture "$file" 261115002 2026.11.15.002 2026-11-15 261110001 2026-11-15
  expect_result "same-day sequence after historical baseline exception" pass 2026-11-20

  write_fixture "$file" 261120003 2026.11.20.003 2026-11-20 261120001 2026-11-20
  expect_result "skipped same-day sequence" fail 2026-11-20

  write_fixture "$file" 261120001 2026.11.20.001 2026-11-20 261120001 2026-11-20
  expect_result "duplicate already-distributed version" fail 2026-11-20

  write_fixture "$file" 261119001 2026.11.20.001 2026-11-20 261110001 2026-11-15
  expect_result "mismatched version-code date prefix" fail 2026-11-20

  write_fixture "$file" 261120001 2026.11.20 2026-11-20 261110001 2026-11-15
  expect_result "historical-style name rejected for a new candidate" fail 2026-11-20

  write_fixture "$file" 260230001 2026.02.30.001 2026-02-30 260229001 2026-02-29
  expect_result "invalid calendar date" fail 2026-11-20

  write_fixture "$file" 261121001 2026.11.21.001 2026-11-21 261110001 2026-11-15
  expect_result "future candidate date in India timezone" fail 2026-11-20

  write_fixture "$file" 261120000 2026.11.20.000 2026-11-20 261110001 2026-11-15
  expect_result "sequence zero rejected" fail 2026-11-20

  write_fixture "$file" 000101001 2100.01.01.001 2100-01-01 991231999 2099-12-31
  expect_result "two-digit-year rollover rejected" fail 2100-01-01

  write_fixture "$file" 991231999 2099.12.31.999 2099-12-31 991231998 2099-12-31
  expect_result "last supported year remains within Android version-code limit" pass 2099-12-31

  write_fixture "$file" 991231999 2099.12.31.999 2099-12-31 991231998 2099-12-31
  expect_result "runtime date after the two-digit-year rollover is rejected" fail 2100-01-01

  printf '\nSelf-test summary: %s tests, %s failures.\n' "$tests_run" "$tests_failed"
  rm -rf "$temp_dir"
  [[ "$tests_failed" -eq 0 ]]
}

if [[ "${1:-}" == "--self-test" ]]; then
  run_self_tests
  exit $?
fi

VERSION_FILE="${1:-release-version.properties}"
validate_file "$VERSION_FILE" "$(TZ=Asia/Kolkata date +%F)"
