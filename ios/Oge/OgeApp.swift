import SwiftUI

@main
struct OgeApp: App {
    var body: some Scene {
        WindowGroup { AccountView() }
    }
}

@MainActor
private final class Account: ObservableObject {
    enum Screen { case login, loadingProfile, profile(Profile), retryProfile }
    @Published var screen = Screen.login
    @Published var busy = false
    @Published var message = ""
    private let api = OgeAPI()
    private var token: String?

    func login(email: String, password: String) async {
        guard !busy else { return }
        busy = true
        message = ""
        do {
            token = try await api.signIn(email: email, password: password)
            await loadProfile()
        } catch OgeError.unauthorized {
            message = "Check your email and linked Oge password."
        } catch OgeError.throttled {
            message = "Too many attempts. Try again later."
        } catch {
            message = "Couldn’t reach Oge. Check your connection and try again."
        }
        busy = false
    }

    func refresh() async {
        guard !busy else { return }
        busy = true
        await loadProfile()
        busy = false
    }

    private func loadProfile() async {
        guard let token else { return }
        screen = .loadingProfile
        do {
            screen = .profile(try await api.profile(token: token))
            message = ""
        } catch OgeError.unauthorized {
            self.token = nil
            message = "Your session expired. Sign in again."
            screen = .login
        } catch {
            message = "Couldn’t load your profile. Check your connection and try again."
            screen = .retryProfile
        }
    }

    func logout() async {
        guard !busy, let token else { return }
        busy = true
        self.token = nil
        screen = .login
        message = ""
        do {
            try await api.signOut(token: token)
            message = "Signed out."
        } catch OgeError.unauthorized {
            message = "Signed out."
        } catch {
            message = "Signed out on this iPhone. The server session will expire automatically."
        }
        busy = false
    }
}

private struct AccountView: View {
    @StateObject private var account = Account()
    @State private var email = ""
    @State private var password = ""

    var body: some View {
        NavigationStack {
            Form {
                switch account.screen {
                case .login:
                    Section("Sign in to Oge") {
                        TextField("Email address", text: $email)
                            .keyboardType(.emailAddress).textContentType(.username)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                        SecureField("Oge password", text: $password)
                            .textContentType(.password).onSubmit(submit)
                        Button(action: submit) {
                            if account.busy { ProgressView() } else { Text("Sign in") }
                        }.disabled(!canSubmit)
                    }
                case .loadingProfile:
                    ProgressView("Loading profile…")
                case .profile(let user):
                    Section("Profile") {
                        if !user.name.isEmpty { LabeledContent("Name", value: user.name) }
                        LabeledContent("Email", value: user.email)
                    }
                    if user.setupRequired {
                        Section("Finish setup on your computer") {
                            Text("Open oge.noyau.in on your computer and finish setup using this email.")
                            Button("Check setup") { Task { await account.refresh() } }
                        }
                    }
                    signOut
                case .retryProfile:
                    Button("Retry profile") { Task { await account.refresh() } }
                    signOut
                }
                if !account.message.isEmpty {
                    Text(account.message).foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Oge")
            .tint(Color(red: 0.21, green: 0.47, blue: 0.35))
        }
    }

    private var signOut: some View {
        Button("Sign out", role: .destructive) {
            email = ""
            password = ""
            Task { await account.logout() }
        }.disabled(account.busy)
    }
    private var canSubmit: Bool {
        !email.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !password.isEmpty && !account.busy
    }
    private func submit() {
        guard canSubmit else { return }
        let address = email.trimmingCharacters(in: .whitespacesAndNewlines)
        let secret = password
        password = ""
        Task { await account.login(email: address, password: secret) }
    }
}
