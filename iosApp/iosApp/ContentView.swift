import SwiftUI

private let priorities: [PbPriority] = [.low, .medium, .high, .urgent]
private let statuses: [PbStatus] = [.todo, .inProgress, .done, .archived]

struct ContentView: View {
    @StateObject private var vm = GrpcTasksViewModel()

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    connection
                    status
                    unary
                    if vm.state.lastTask != nil { updateLast }
                    filter
                    streaming
                    tasksList
                    events
                }
                .padding()
            }
            .navigationTitle("gRPC Tasks (grpc-swift)")
        }
    }

    private var connection: some View {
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

    private var status: some View {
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
                    Button("clear") { vm.clearError() }.font(.footnote)
                }
            }
            if let t = vm.state.lastTask {
                Text("🎯 selected: \(t.title) (\(t.id.prefix(8))…)")
                    .font(.footnote).foregroundColor(.blue)
            }
        }
        .padding(8)
        .background(Color.gray.opacity(0.1))
        .cornerRadius(8)
    }

    private var unary: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Unary").font(.headline)
            wrappedButtons {
                Button("CreateTask") { vm.createSampleTask() }
                Button("GetTask(last)") { vm.getLast() }.disabled(vm.state.lastTask == nil)
                Button("DeleteTask(last)") { vm.deleteLast() }.disabled(vm.state.lastTask == nil)
                Button("BulkCreate x3") { vm.bulkCreate() }
            }
        }
    }

    private var updateLast: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Update last task").font(.headline)
            labeled("Status") {
                ForEach(statuses, id: \.self) { s in
                    Button(GrpcTasksViewModel.label(s)) { vm.updateStatus(s) }
                }
            }
            labeled("Priority") {
                ForEach(priorities, id: \.self) { p in
                    Button(GrpcTasksViewModel.label(p)) { vm.updatePriority(p) }
                }
            }
            wrappedButtons {
                Button("Title → Renamed") { vm.updateTitle("Renamed \(Int.random(in: 10...99))") }
                Button("Tags → ios,edited") { vm.updateTags(["ios", "edited"]) }
            }
        }
    }

    private var filter: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("ListTasks (server streaming)").font(.headline)
            Button("Refresh (no filter)") { vm.refresh() }.buttonStyle(.bordered)
            labeled("by status") {
                ForEach(statuses, id: \.self) { s in
                    Button(GrpcTasksViewModel.label(s)) { vm.listByStatus(s) }
                }
            }
            labeled("by priority") {
                ForEach(priorities, id: \.self) { p in
                    Button(GrpcTasksViewModel.label(p)) { vm.listByPriority(p) }
                }
            }
            wrappedButtons {
                Button("tag=ios") { vm.listByTag("ios") }
                Button("tag=bulk") { vm.listByTag("bulk") }
                Button("tag=sample") { vm.listByTag("sample") }
            }
        }
    }

    private var streaming: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("WatchEvents (server streaming)").font(.headline)
            Button(vm.state.isWatching ? "Stop watching" : "Start watching") { vm.toggleWatching() }
                .buttonStyle(.borderedProminent)
                .tint(vm.state.isWatching ? .red : .blue)
        }
    }

    private var tasksList: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Tasks (\(vm.state.tasks.count))").font(.headline)
            if vm.state.tasks.isEmpty {
                Text("No tasks.").font(.footnote).foregroundColor(.secondary)
            }
            ForEach(Array(vm.state.tasks.enumerated()), id: \.offset) { _, task in
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(GrpcTasksViewModel.summary(task)).font(.subheadline)
                        Text(task.id.prefix(8) + "…").font(.caption2).foregroundColor(.secondary)
                        if !task.tags.isEmpty {
                            Text("tags: \(task.tags.joined(separator: ", "))")
                                .font(.caption2).foregroundColor(.secondary)
                        }
                    }
                    Spacer()
                    Button("delete") { vm.delete(id: task.id) }
                        .font(.caption).foregroundColor(.red)
                }
                .padding(6)
                .background(Color.gray.opacity(0.05))
                .cornerRadius(6)
            }
        }
    }

    private var events: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Events (\(vm.state.events.count))").font(.headline)
            if vm.state.events.isEmpty {
                Text("No events. Start watching and mutate something.")
                    .font(.footnote).foregroundColor(.secondary)
            }
            ForEach(Array(vm.state.events.enumerated()), id: \.offset) { _, ev in
                Text(GrpcTasksViewModel.summary(ev)).font(.caption)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    @ViewBuilder
    private func labeled<Content: View>(_ title: String, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption)
            wrappedButtons { content() }
        }
    }

    @ViewBuilder
    private func wrappedButtons<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        HStack { content() }.buttonStyle(.bordered)
    }
}

struct ContentView_Previews: PreviewProvider {
    static var previews: some View { ContentView() }
}
