# SkipTap — GitHub Actions APK ビルドガイド

このリポジトリには **GitHub Actions** 用の自動ビルドワークフロー（`.github/workflows/build-apk.yml`）が含まれています。

## 1. GitHub 上で APK を自動作成する手順（シークレット設定不要）

1. このプロジェクトを GitHub リポジトリへ Push します（`main` または `master` ブランチ）。
2. GitHub のリポジトリページ上部にある **Actions** タブを開きます。
3. **Build Android APK** ワークフローが自動実行されます（手動で実行したい場合は **Run workflow** ボタンを押してください）。
4. 完了後、ワークフロー結果画面の **Artifacts** 欄にある **`SkipTap-debug-apk`** をクリックすると `SkipTap-debug.apk` をダウンロードできます。

> `debug.keystore.base64` からビルド時に自動で署名鍵を展開するため、GitHub Secrets を何も設定しなくてもそのまま Android 実機へインストール可能な APK が生成されます。

## 2. タグ Push で Releases ページへ APK を自動公開する

```bash
git tag v1.0.0
git push origin v1.0.0
```

`v*` タグを Push すると、GitHub の **Releases** ページに APK ファイルが自動添付されます。

## 3. 署名付き Release APK をビルドする場合（任意）

GitHub リポジトリの **Settings → Secrets and variables → Actions** に以下を登録し、タグ Push または手動実行（`build_type: both`）を行うと `SkipTap-release.apk` も生成されます。

- `KEYSTORE_BASE64`: `base64 -w 0 my-upload-key.jks` の出力文字列（key alias は `upload`）
- `STORE_PASSWORD`: キーストアのパスワード
- `KEY_PASSWORD`: キーのパスワード
