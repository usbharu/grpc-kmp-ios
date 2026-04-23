import Foundation
import GRPCCore
import GRPCNIOTransportHTTP2
import SwiftProtobuf

typealias PbTask = Dev_Usbharu_Myapplication_Tasks_Task
typealias PbTaskEvent = Dev_Usbharu_Myapplication_Tasks_TaskEvent
typealias PbPriority = Dev_Usbharu_Myapplication_Tasks_Priority
typealias PbStatus = Dev_Usbharu_Myapplication_Tasks_Status
typealias PbCreateReq = Dev_Usbharu_Myapplication_Tasks_CreateTaskRequest
typealias PbListReq = Dev_Usbharu_Myapplication_Tasks_ListTasksRequest
typealias PbUpdateReq = Dev_Usbharu_Myapplication_Tasks_UpdateTaskRequest
typealias PbDeleteReq = Dev_Usbharu_Myapplication_Tasks_DeleteTaskRequest
typealias PbWatchReq = Dev_Usbharu_Myapplication_Tasks_WatchEventsRequest
typealias PbTagsUpdate = Dev_Usbharu_Myapplication_Tasks_TagsUpdate
typealias TaskServiceClient = Dev_Usbharu_Myapplication_Tasks_TaskService.Client<HTTP2ClientTransport.Posix>

@MainActor
final class GrpcTasksViewModel: ObservableObject {
    struct UiState {
        var isLoading = false
        var tasks: [PbTask] = []
        var lastTask: PbTask? = nil
        var lastMessage = "Ready."
        var lastError: String? = nil
        var events: [PbTaskEvent] = []
        var isWatching = false
    }

    @Published var state = UiState()
    @Published var host: String = "127.0.0.1"
    @Published var port: String = "9090"

    private var runTask: Task<Void, Never>?
    private var watchTask: Task<Void, Never>?
    private var client: TaskServiceClient?
    private var transport: HTTP2ClientTransport.Posix?
    private var creationCounter = 0

    init() {
        reconnect()
    }

    func reconnect() {
        shutdown()
        let hostCopy = host
        let portVal = Int(port) ?? 9090
        runTask = Task { [weak self] in
            do {
                let transport = try HTTP2ClientTransport.Posix(
                    target: .dns(host: hostCopy, port: portVal),
                    transportSecurity: .plaintext
                )
                let grpcClient = GRPCClient(transport: transport)
                let taskClient = TaskServiceClient(wrapping: grpcClient)
                await MainActor.run {
                    self?.transport = transport
                    self?.client = taskClient
                }
                try await grpcClient.runConnections()
            } catch {
                await MainActor.run {
                    self?.state.lastError = "connect failed: \(error)"
                }
            }
        }
    }

    func shutdown() {
        watchTask?.cancel()
        watchTask = nil
        runTask?.cancel()
        runTask = nil
        client = nil
        transport = nil
    }

    // MARK: RPC wrappers

    func refresh() { run("listTasks") { c in
        let items = try await c.listTasks(PbListReq()) { resp in
            var out: [PbTask] = []
            for try await msg in resp.messages { out.append(msg) }
            return out
        }
        self.state.tasks = items
        self.state.lastMessage = "Loaded \(items.count) tasks"
    } }

    func createSampleTask() { run("createTask") { c in
        self.creationCounter += 1
        let counter = self.creationCounter
        var req = PbCreateReq()
        req.title = "iOS sample #\(counter)"
        req.description_p = "Created from iOS (grpc-swift)"
        req.priority = [PbPriority.low, .medium, .high, .urgent][counter % 4]
        req.tags = ["ios", "sample", "round\(counter)"]
        req.labels = ["origin": "ios-app", "round": String(counter)]
        var assignee = PbTask.Assignee()
        assignee.userID = "ios-user"
        assignee.displayName = "iOS User"
        req.assignee = assignee
        let created = try await c.createTask(req)
        let items = try await c.listTasks(PbListReq()) { r in
            var out: [PbTask] = []
            for try await m in r.messages { out.append(m) }
            return out
        }
        self.state.lastTask = created
        self.state.tasks = items
        self.state.lastMessage = "Created \(created.id.prefix(8))… (\(created.title))"
    } }

    func getLast() {
        guard let id = state.lastTask?.id else { return }
        run("getTask") { c in
            var req = Dev_Usbharu_Myapplication_Tasks_GetTaskRequest()
            req.id = id
            let t = try await c.getTask(req)
            self.state.lastTask = t
            self.state.lastMessage = "Got \(t.title)"
        }
    }

    func updateStatus(_ s: PbStatus) {
        guard let id = state.lastTask?.id else { return }
        run("updateStatus") { c in
            var req = PbUpdateReq()
            req.id = id
            req.newStatus = s
            let t = try await c.updateTask(req)
            await self.refreshAfter(t) { "Status → \(Self.label(s))" }
        }
    }

    func updatePriority(_ p: PbPriority) {
        guard let id = state.lastTask?.id else { return }
        run("updatePriority") { c in
            var req = PbUpdateReq()
            req.id = id
            req.newPriority = p
            let t = try await c.updateTask(req)
            await self.refreshAfter(t) { "Priority → \(Self.label(p))" }
        }
    }

    func updateTitle(_ newTitle: String) {
        guard let id = state.lastTask?.id else { return }
        run("updateTitle") { c in
            var req = PbUpdateReq()
            req.id = id
            req.newTitle = newTitle
            let t = try await c.updateTask(req)
            await self.refreshAfter(t) { "Title updated" }
        }
    }

    func updateTags(_ tags: [String]) {
        guard let id = state.lastTask?.id else { return }
        run("updateTags") { c in
            var req = PbUpdateReq()
            req.id = id
            var tu = PbTagsUpdate()
            tu.tags = tags
            req.newTags = tu
            let t = try await c.updateTask(req)
            await self.refreshAfter(t) { "Tags → \(tags.joined(separator: ","))" }
        }
    }

    func deleteLast() {
        guard let id = state.lastTask?.id else { return }
        delete(id: id)
    }

    func delete(id: String) {
        run("deleteTask") { c in
            var req = PbDeleteReq()
            req.id = id
            let resp = try await c.deleteTask(req)
            let items = try await c.listTasks(PbListReq()) { r in
                var out: [PbTask] = []
                for try await m in r.messages { out.append(m) }
                return out
            }
            self.state.tasks = items
            self.state.lastTask = nil
            self.state.lastMessage = resp.success ? "Deleted \(id.prefix(8))…" : "Nothing to delete"
        }
    }

    func listByStatus(_ s: PbStatus) { run("listByStatus") { c in
        var req = PbListReq()
        req.byStatus = s
        let items = try await c.listTasks(req) { r in
            var out: [PbTask] = []
            for try await m in r.messages { out.append(m) }
            return out
        }
        self.state.tasks = items
        self.state.lastMessage = "Filter status=\(Self.label(s)) → \(items.count)"
    } }

    func listByPriority(_ p: PbPriority) { run("listByPriority") { c in
        var req = PbListReq()
        req.byPriority = p
        let items = try await c.listTasks(req) { r in
            var out: [PbTask] = []
            for try await m in r.messages { out.append(m) }
            return out
        }
        self.state.tasks = items
        self.state.lastMessage = "Filter priority=\(Self.label(p)) → \(items.count)"
    } }

    func listByTag(_ tag: String) { run("listByTag") { c in
        var req = PbListReq()
        req.byTag = tag
        let items = try await c.listTasks(req) { r in
            var out: [PbTask] = []
            for try await m in r.messages { out.append(m) }
            return out
        }
        self.state.tasks = items
        self.state.lastMessage = "Filter tag=\(tag) → \(items.count)"
    } }

    func bulkCreate(count: Int = 3) { run("bulkCreate") { c in
        let resp = try await c.bulkCreate(requestProducer: { writer in
            for i in 1...count {
                var req = PbCreateReq()
                req.title = "iOSBulk #\(i)"
                req.description_p = "Bulk-created"
                req.priority = .low
                req.tags = ["bulk"]
                try await writer.write(req)
            }
        })
        let items = try await c.listTasks(PbListReq()) { r in
            var out: [PbTask] = []
            for try await m in r.messages { out.append(m) }
            return out
        }
        self.state.tasks = items
        self.state.lastMessage = "Bulk created \(resp.createdCount)"
    } }

    func toggleWatching() {
        if let w = watchTask, !w.isCancelled {
            w.cancel()
            watchTask = nil
            state.isWatching = false
            state.lastMessage = "Stopped watching"
            return
        }
        guard let c = client else {
            state.lastError = "client not ready"
            return
        }
        state.isWatching = true
        state.events = []
        state.lastMessage = "Watching events…"
        let captured = c
        watchTask = Task { [weak self] in
            do {
                try await captured.watchEvents(PbWatchReq()) { resp in
                    for try await ev in resp.messages {
                        await MainActor.run {
                            guard let self = self else { return }
                            self.state.events = ([ev] + self.state.events).prefix(50).map { $0 }
                        }
                    }
                }
            } catch {
                await MainActor.run {
                    self?.state.isWatching = false
                    self?.state.lastError = "watch: \(error)"
                }
                return
            }
            await MainActor.run {
                self?.state.isWatching = false
            }
        }
    }

    func clearError() { state.lastError = nil }

    // MARK: helpers

    private func refreshAfter(_ t: PbTask, _ message: () -> String) async {
        state.lastTask = t
        state.lastMessage = message()
        if let c = client {
            let items = try? await c.listTasks(PbListReq()) { r in
                var out: [PbTask] = []
                for try await m in r.messages { out.append(m) }
                return out
            }
            if let items = items { state.tasks = items }
        }
    }

    private func run(_ name: String, _ body: @escaping (TaskServiceClient) async throws -> Void) {
        guard let c = client else {
            state.lastError = "client not ready"
            return
        }
        state.isLoading = true
        state.lastError = nil
        Task { [weak self] in
            do {
                try await body(c)
            } catch {
                await MainActor.run { self?.state.lastError = "\(name) failed: \(error)" }
            }
            await MainActor.run { self?.state.isLoading = false }
        }
    }

    static func label(_ p: PbPriority) -> String {
        switch p {
        case .unspecified: return "UNSPECIFIED"
        case .low: return "LOW"
        case .medium: return "MEDIUM"
        case .high: return "HIGH"
        case .urgent: return "URGENT"
        case .UNRECOGNIZED(let n): return "UNRECOGNIZED(\(n))"
        }
    }

    static func label(_ s: PbStatus) -> String {
        switch s {
        case .unspecified: return "UNSPECIFIED"
        case .todo: return "TODO"
        case .inProgress: return "IN_PROGRESS"
        case .done: return "DONE"
        case .archived: return "ARCHIVED"
        case .UNRECOGNIZED(let n): return "UNRECOGNIZED(\(n))"
        }
    }

    static func summary(_ t: PbTask) -> String {
        "[\(label(t.status))|\(label(t.priority))] \(t.title)"
    }

    static func summary(_ ev: PbTaskEvent) -> String {
        switch ev.event {
        case .created(let t): return "[\(ev.atMillis)] CREATED \(t.id.prefix(8))… \(t.title)"
        case .updated(let t): return "[\(ev.atMillis)] UPDATED \(t.id.prefix(8))… \(t.title)"
        case .deletedID(let id): return "[\(ev.atMillis)] DELETED \(id.prefix(8))…"
        case .none: return "[\(ev.atMillis)] <empty>"
        }
    }
}
