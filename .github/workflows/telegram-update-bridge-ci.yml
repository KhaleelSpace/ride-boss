name: Ride Boss Android & Backend Regression Checks

on:
  push:
    branches:
      - feature/telegram-update-bridge
      - feature/smartdrivo-functional-parity
  pull_request:
    paths:
      - 'backend/**'
      - 'app/**'
      - '.github/workflows/telegram-update-bridge-ci.yml'
      - 'release-version.properties'
      - 'scripts/validate-release-version.sh'

permissions:
  contents: read

jobs:
  backend:
    name: Backend build and update bridge tests
    runs-on: ubuntu-latest
    services:
      postgres:
        image: postgres:16
        env:
          POSTGRES_USER: telegram_bridge_ci
          POSTGRES_PASSWORD: telegram_bridge_ci_only
          POSTGRES_DB: rideboss_bridge_ci
        ports:
          - 5432:5432
        options: >-
          --health-cmd "pg_isready -U telegram_bridge_ci -d rideboss_bridge_ci"
          --health-interval 10s
          --health-timeout 5s
          --health-retries 5
    env:
      NODE_ENV: test
      DATABASE_URL: postgresql://telegram_bridge_ci:telegram_bridge_ci_only@localhost:5432/rideboss_bridge_ci?schema=public
      JWT_ACCESS_SECRET: bridge-ci-access-secret-123456789
      JWT_REFRESH_SECRET: bridge-ci-refresh-secret-123456789
      ADMIN_SESSION_SECRET: bridge-ci-admin-secret-123456789
      ADMIN_INITIAL_EMAIL: admin@rideboss.app
      ADMIN_INITIAL_PASSWORD: ChangeMeImmediately123!
    defaults:
      run:
        working-directory: backend
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: '22'
          cache: npm
          cache-dependency-path: backend/package-lock.json
      - run: npm ci
      - run: npx prisma generate
      - name: Prepare disposable PostgreSQL only (never Neon)
        run: npx prisma db push --skip-generate
      - run: npm run seed
      - name: TypeScript build
        run: npm run build
      - name: Update bridge backend tests
        run: npx tsx --test src/tests/telegram-update-bridge.test.ts
      - name: Authentication, device binding and session takeover integration tests
        # Run the node:test suite in-process. The Node test-runner worker IPC
        # intermittently fails to deserialize this TypeScript suite on CI.
        run: npx tsx src/tests/suite.test.ts

  android:
    name: Android bridge, filters & Rapido regression tests
    runs-on: ubuntu-latest
    env:
      BASE_SHA: ${{ github.event.pull_request.base.sha || github.event.before }}
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '9.3.1'
      - name: CI-only Gradle wrapper
        run: |
          gradle wrapper --gradle-version 9.3.1 --distribution-type bin
          chmod +x ./gradlew
      - name: Disposable debug signing only
        run: |
          keytool -genkeypair -v -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 365 -dname "CN=Android Debug,O=Android,C=US" -noprompt
      - name: Protected Rapido Accessibility executor routines unchanged
        run: |
          python3 - <<'PY'
          import os, subprocess
          base = os.environ["BASE_SHA"]
          head = os.environ.get("GITHUB_SHA", "HEAD")
          protected = [
              # Preserve physical Accept target acquisition and click dispatch.
              # Exclude the post-dispatch observation switch, not the action itself.
              ("app/src/main/java/com/example/platform/PlatformAdapters.kt",
               "    override fun performAcceptAndVerify(", "        // Fast non-blocking verification:"),
              # Preserve Reject foreground/root and in-flight duplicate guards.
              # Keep the existing card-local target selection and ACTION_CLICK block exact;
              # only the strict current-root retry validator may differ.
              ("app/src/main/java/com/example/platform/PlatformAdapters.kt",
               "    override fun performReject(rootNode:", "        fun attemptReject(searchRoot: AccessibilityNodeInfo, attemptLabel: String): Boolean {"),
              # Preserve the physical Reject bounds validation and ACTION_CLICK dispatch.
              # Reviewed-card selection is separately regression-tested; it may evolve to
              # select one uniquely matching card without changing the click primitive.
              ("app/src/main/java/com/example/platform/PlatformAdapters.kt",
               "            val rejectBounds = Rect()", "            return clicked"),
              # Preserve existing Accept node detection and validation.
              ("app/src/main/java/com/example/platform/PlatformAdapters.kt",
               "    fun findAcceptNode(root:", "    fun findRejectNode(root:"),
              # Preserve lower-level clickable resolution and accessibility action semantics.
              ("app/src/main/java/com/example/platform/PlatformAdapters.kt",
               "    private fun findClickableTarget(", "    private fun isClickableOrHasClickAction("),
              # Preserve the live service's foreground safety and fresh root lookup.
              ("app/src/main/java/com/example/service/RideAccessibilityService.kt",
               "    fun performTapGesture(", "    fun isRideBossPackage("),
              ("app/src/main/java/com/example/service/RideAccessibilityService.kt",
               "    fun findPlatformRootNodeForPackage(", "    fun getCoordinator("),
          ]
          def region(rev, path, start, end):
              source = subprocess.check_output(["git", "show", f"{rev}:{path}"], text=True)
              first = source.index(start)
              last = source.index(end, first)
              return source[first:last]
          def normalize_telemetry_hook(source):
              # Permit only no-op observer notifications after a successful
              # ACTION_CLICK / verified gesture dispatch; all action logic stays exact.
              return (source
                  .replace("            if (dispatched) onAcceptActionDispatched?.invoke()\n", "")
                  .replace("                if (clickDispatched) onAcceptActionDispatched?.invoke()\n", ""))

          for path, start, end in protected:
              before = region(base, path, start, end)
              after = region(head, path, start, end)
              if normalize_telemetry_hook(before) != normalize_telemetry_hook(after):
                  raise SystemExit(f"Protected Rapido executor routine changed: {path} {start.strip()}")
          print("Protected Rapido Accessibility Accept/Reject click dispatch, card targeting and root-safety routines; only scoped post-dispatch telemetry observer calls are permitted.")
          PY

      - name: Release metadata and approved pipeline validation
        run: |
          test -n "$BASE_SHA"
          if [[ "$GITHUB_HEAD_REF" == "fix/customer-release-update-pipeline" ]]; then
            # This branch may update release metadata/build wiring only; protected live ride logic remains unchanged.
            git diff --exit-code "$BASE_SHA" HEAD -- app/src/main/java/com/example/service/RideAccessibilityService.kt
            bash scripts/validate-release-version.sh --self-test
            bash scripts/validate-release-version.sh release-version.properties
          elif [[ "$GITHUB_HEAD_REF" == "feature/date-based-versioning" ]]; then
            git diff --exit-code "$BASE_SHA" HEAD -- app/src/main/java/com/example/service/RideAccessibilityService.kt app/build.gradle.kts
            bash scripts/validate-release-version.sh
          else
            git diff --exit-code "$BASE_SHA" HEAD -- app/build.gradle.kts release-version.properties scripts/validate-release-version.sh
          fi

      - name: Bridge, filter and Rapido offer-identity tests
        run: |
          ./gradlew :app:testDebugUnitTest \
            --tests com.example.TelegramUpdateBridgeTest \
            --tests com.example.DynamicExtraAmountFiltersTest \
            --tests com.example.DynamicFilterMasterToggleTest \
            --tests com.example.DynamicFilterValidationTest \
            --tests com.example.NormalExtraOrCompositionTest \
            --tests com.example.HomeFilterUiContractTest \
            --tests com.example.MainFilterPersistenceRegressionTest \
            --tests com.example.CompleteLocationMatchingTest \
            --tests com.example.LiveRapidoOfferIdentityTest \
            --tests com.example.RapidoLiveActionTest
      - name: Compile debug APK only (no publication or installation)
        run: ./gradlew :app:assembleDebug
      - name: Upload CI debug APK for inspection (temporary CI signing; not an update for an existing signed install)
        uses: actions/upload-artifact@v4
        with:
          name: ride-boss-pr127-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
          if-no-files-found: error
          retention-days: 7
