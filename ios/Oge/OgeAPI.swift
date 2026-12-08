import Foundation

struct Profile: Decodable {
    let name: String
    let email: String
    let setupRequired: Bool
}

enum OgeError: Error {
    case unauthorized, throttled, unavailable
}

private final class NoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

struct OgeAPI {
    private let session: URLSession
    // Existing mobile endpoints accept the same linked Oge credentials on either platform.
    private let base = URL(string: "https://oge.noyau.in/api/android/")!

    init() {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.urlCredentialStorage = nil
        config.timeoutIntervalForRequest = 20
        session = URLSession(configuration: config, delegate: NoRedirect(), delegateQueue: nil)
    }

    private func request(_ route: String, method: String, token: String? = nil, body: Data? = nil) async throws -> Data {
        var call = URLRequest(url: base.appendingPathComponent(route))
        call.httpMethod = method
        call.httpBody = body
        call.setValue("application/json", forHTTPHeaderField: "Accept")
        if body != nil { call.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        if let token { call.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        let (data, response) = try await session.data(for: call)
        switch (response as? HTTPURLResponse)?.statusCode {
        case 200: return data
        case 401: throw OgeError.unauthorized
        case 429: throw OgeError.throttled
        default: throw OgeError.unavailable
        }
    }

    func signIn(email: String, password: String) async throws -> String {
        struct Grant: Decodable { let token: String }
        let body = try JSONEncoder().encode(["email": email, "password": password])
        let data = try await request("password", method: "POST", body: body)
        let grant = try JSONDecoder().decode(Grant.self, from: data)
        guard !grant.token.isEmpty else { throw OgeError.unavailable }
        return grant.token
    }

    func profile(token: String) async throws -> Profile {
        let data = try await request("session", method: "GET", token: token)
        return try JSONDecoder().decode(Profile.self, from: data)
    }

    func signOut(token: String) async throws {
        _ = try await request("session", method: "DELETE", token: token)
    }
}
