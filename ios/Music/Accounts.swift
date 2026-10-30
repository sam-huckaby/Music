import Foundation
import Security

@MainActor @Observable final class Accounts {
    var profiles: [Profile] = []
    private(set) var saveError: String?
    var activeID: String? { didSet { UserDefaults.standard.set(activeID, forKey: "activeID") } }
    var reducedArtwork: Bool {
        didSet { UserDefaults.standard.set(reducedArtwork, forKey: "reducedArtwork") }
    }
    var visualization: String {
        didSet { UserDefaults.standard.set(visualization, forKey: "visualization") }
    }
    var active: Profile? { profiles.first { $0.id == activeID } ?? profiles.first }

    init() {
        activeID = UserDefaults.standard.string(forKey: "activeID")
        reducedArtwork = UserDefaults.standard.object(forKey: "reducedArtwork") as? Bool ?? true
        visualization = UserDefaults.standard.string(forKey: "visualization") ?? "cover"
        guard let data = UserDefaults.standard.data(forKey: "profiles"),
              let metadata = try? JSONDecoder().decode([Profile].self, from: data) else { return }
        profiles = metadata.map { item in
            var item = item
            item.password = Self.password(item.id) ?? ""
            return item
        }
    }

    @discardableResult func save(_ profile: Profile) -> Bool {
        saveError = nil
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "com.samhuckaby.music.profiles", kSecAttrAccount as String: profile.id]
        let data = Data(profile.password.utf8)
        let result: OSStatus
        if Self.password(profile.id) != nil {
            result = SecItemUpdate(query as CFDictionary, [kSecValueData as String: data] as CFDictionary)
        } else {
            var attributes = query
            attributes[kSecValueData as String] = data
            attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            result = SecItemAdd(attributes as CFDictionary, nil)
        }
        guard result == errSecSuccess else {
            let detail = SecCopyErrorMessageString(result, nil) as String? ?? "Unknown Keychain error"
            saveError = "Keychain error \(result): \(detail)"
            return false
        }
        if let index = profiles.firstIndex(where: { $0.id == profile.id }) { profiles[index] = profile }
        else { profiles.append(profile) }
        if activeID == nil { activeID = profile.id }
        persist()
        return true
    }

    func select(_ id: String) { if profiles.contains(where: { $0.id == id }) { activeID = id } }

    func remove(_ id: String) {
        guard profiles.count > 1 else { return }
        profiles.removeAll { $0.id == id }
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "com.samhuckaby.music.profiles", kSecAttrAccount as String: id]
        SecItemDelete(query as CFDictionary)
        if activeID == id { activeID = profiles.first?.id }
        persist()
    }

    private func persist() {
        let safe = profiles.map { profile -> Profile in
            var copy = profile; copy.password = ""; return copy
        }
        UserDefaults.standard.set(try? JSONEncoder().encode(safe), forKey: "profiles")
    }

    private static func password(_ id: String) -> String? {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "com.samhuckaby.music.profiles", kSecAttrAccount as String: id,
            kSecReturnData as String: true, kSecMatchLimit as String: kSecMatchLimitOne]
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
