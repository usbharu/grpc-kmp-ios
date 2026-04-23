import SwiftUI
import Shared

// MARK: - ViewModel wrapper

final class TasksViewModelWrapper: ObservableObject {
    @Published var state: TasksUiState
    @Published var host: String = "127.0.0.1"
    @Published var port: String = "9090"

    private var viewModel: TasksViewModel
    private var cancellable: Cancellable?

    init() {
        let vm = TasksViewModel(host: "127.0.0.1", port: 9090)
        self.viewModel = vm
        self.state = vm.currentState()
        self.cancellable = vm.observe { [weak self] next in
            DispatchQueue.main.async { self?.state = next }
        }
    }

    func reconnect() {
        cancellable?.cancel()
        viewModel.shutdown()
        let newPort = Int32(port) ?? 9090
        let vm = TasksViewModel(host: host, port: newPort)
        self.viewModel = vm
        self.state = vm.currentState()
        self.cancellable = vm.observe { [weak self] next in
            DispatchQueue.main.async { self?.state = next }
        }
    }

    // MARK: RPC actions
    func refresh() { viewModel.refresh() }
    func createSampleTask() { viewModel.createSampleTask() }
    func getLastTask() {
        guard let id = state.lastTask?.id else { return }
        viewModel.getTask(id: id)
    }
    func updateStatus(_ status: TasksStatus) {
        guard let id = state.lastTask?.id else { return }
        viewModel.updateStatus(id: id, status: status)
    }
    func updatePriority(_ priority: TasksPriority) {
        guard let id = state.lastTask?.id else { return }
        viewModel.updatePriority(id: id, priority: priority)
    }
    func updateTitle(_ title: String) {
        guard let id = state.lastTask?.id else { return }
        viewModel.updateTitle(id: id, newTitle: title)
    }
    func updateTags(_ tags: [String]) {
        guard let id = state.lastTask?.id else { return }
        viewModel.updateTags(id: id, tags: tags)
    }
    func deleteTask(_ id: String) { viewModel.deleteTask(id: id) }
    func listByStatus(_ status: TasksStatus) { viewModel.listByStatus(status: status) }
    func listByPriority(_ priority: TasksPriority) { viewModel.listByPriority(priority: priority) }
    func listByTag(_ tag: String) { viewModel.listByTag(tag: tag) }
    func bulkCreate() { viewModel.bulkCreateSamples(count: 3) }
    func toggleWatching() { viewModel.toggleWatching() }
    func clearError() { viewModel.clearError() }

    deinit {
        cancellable?.cancel()
        viewModel.shutdown()
    }
}

// MARK: - UI

struct ContentView: View {
    @StateObject private var vm = TasksViewModelWrapper()

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    connectionSection
                    statusSection
                    unaryActionsSection
                    if vm.state.lastTask != nil {
                        editLastTaskSection
                    }
                    filterSection
                    streamingSection
                    tasksListSection
                    eventsSection
                }
                .padding()
            }
            .navigationTitle("gRPC Tasks")
        }
    }

    // MARK: Sections

    private var connectionSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Server").font(.headline)
            HStack {
                TextField("host", text: $vm.host)
                    .textFieldStyle(.roundedBorder)
                    .autocapitalization(.none)
                    .disableAutocorrection(true)
                TextField("port", text: $vm.port)
                    .keyboardType(.numberPad)
                    .textFieldStyle(.roundedBorder)
                    .frame(width: 80)
                Button("Reconnect") { vm.reconnect() }
                    .buttonStyle(.borderedProminent)
            }
        }
    }

    private var statusSection: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(vm.state.isLoading ? "⏳ loading…" : "✅ idle").font(.caption)
                Spacer()
                if vm.state.isWatching { Text("📡 watching").font(.caption) }
            }
            Text(vm.state.lastMessage).font(.footnote).foregroundColor(.secondary)
            if let err = vm.state.lastError {
                HStack {
                    Text("⚠️ \(err)").foregroundColor(.red).font(.footnote)
                    Spacer()
                    Button("clear", action: vm.clearError).font(.footnote)
                }
            }
            if let t = vm.state.lastTask {
                Text("🎯 selected: \(t.title) (\(String(t.id.prefix(8)))…)")
                    .font(.footnote).foregroundColor(.blue)
            }
        }
        .padding(8)
        .background(Color.gray.opacity(0.1))
        .cornerRadius(8)
    }

    private var unaryActionsSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Unary").font(.headline)
            HStack {
                Button("CreateTask") { vm.createSampleTask() }
                Button("GetTask(last)") { vm.getLastTask() }.disabled(vm.state.lastTask == nil)
                Button("DeleteTask(last)") {
                    if let id = vm.state.lastTask?.id { vm.deleteTask(id) }
                }.disabled(vm.state.lastTask == nil)
                Button("BulkCreate x3") { vm.bulkCreate() }
            }
            .buttonStyle(.bordered)
        }
    }

    private var editLastTaskSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Update last task").font(.headline)
            VStack(alignment: .leading, spacing: 4) {
                Text("Status").font(.caption)
                HStack {
                    ForEach(Array(TaskLabels.shared.statuses.enumerated()), id: \.offset) { _, s in
                        Button(TaskLabels.shared.label(status: s)) { vm.updateStatus(s) }
                    }
                }.buttonStyle(.bordered)
            }
            VStack(alignment: .leading, spacing: 4) {
                Text("Priority").font(.caption)
                HStack {
                    ForEach(Array(TaskLabels.shared.priorities.enumerated()), id: \.offset) { _, p in
                        Button(TaskLabels.shared.label(priority: p)) { vm.updatePriority(p) }
                    }
                }.buttonStyle(.bordered)
            }
            HStack {
                Button("Title → Renamed") { vm.updateTitle("Renamed \(Int.random(in: 10...99))") }
                Button("Tags → ios,edited") { vm.updateTags(["ios", "edited"]) }
            }.buttonStyle(.bordered)
        }
    }

    private var filterSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("ListTasks (server streaming)").font(.headline)
            Button("Refresh (no filter)") { vm.refresh() }.buttonStyle(.bordered)
            VStack(alignment: .leading, spacing: 4) {
                Text("by status").font(.caption)
                HStack {
                    ForEach(Array(TaskLabels.shared.statuses.enumerated()), id: \.offset) { _, s in
                        Button(TaskLabels.shared.label(status: s)) { vm.listByStatus(s) }
                    }
                }.buttonStyle(.bordered)
            }
            VStack(alignment: .leading, spacing: 4) {
                Text("by priority").font(.caption)
                HStack {
                    ForEach(Array(TaskLabels.shared.priorities.enumerated()), id: \.offset) { _, p in
                        Button(TaskLabels.shared.label(priority: p)) { vm.listByPriority(p) }
                    }
                }.buttonStyle(.bordered)
            }
            HStack {
                Button("tag=ios") { vm.listByTag("ios") }
                Button("tag=bulk") { vm.listByTag("bulk") }
                Button("tag=sample") { vm.listByTag("sample") }
            }.buttonStyle(.bordered)
        }
    }

    private var streamingSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("WatchEvents (server streaming)").font(.headline)
            Button(vm.state.isWatching ? "Stop watching" : "Start watching") {
                vm.toggleWatching()
            }
            .buttonStyle(.borderedProminent)
            .tint(vm.state.isWatching ? .red : .blue)
        }
    }

    private var tasksListSection: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Tasks (\(vm.state.tasks.count))").font(.headline)
            if vm.state.tasks.isEmpty {
                Text("No tasks.").font(.footnote).foregroundColor(.secondary)
            }
            ForEach(Array(vm.state.tasks.enumerated()), id: \.offset) { _, task in
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(TaskLabels.shared.summary(task: task)).font(.subheadline)
                        Text(String(task.id.prefix(8)) + "…").font(.caption2).foregroundColor(.secondary)
                        if !task.tagsList.isEmpty {
                            Text("tags: \(task.tagsList.joined(separator: ", "))")
                                .font(.caption2).foregroundColor(.secondary)
                        }
                    }
                    Spacer()
                    Button("delete") { vm.deleteTask(task.id) }
                        .font(.caption).foregroundColor(.red)
                }
                .padding(6)
                .background(Color.gray.opacity(0.05))
                .cornerRadius(6)
            }
        }
    }

    private var eventsSection: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Events (\(vm.state.events.count))").font(.headline)
            if vm.state.events.isEmpty {
                Text("No events. Start watching and then mutate something.")
                    .font(.footnote).foregroundColor(.secondary)
            }
            ForEach(Array(vm.state.events.enumerated()), id: \.offset) { _, ev in
                Text(TaskLabels.shared.summary(event: ev))
                    .font(.caption)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }
}

struct ContentView_Previews: PreviewProvider {
    static var previews: some View {
        ContentView()
    }
}
