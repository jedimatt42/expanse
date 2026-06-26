import * as vscode from 'vscode';
import {
  LanguageClient,
  LanguageClientOptions,
  ServerOptions,
  Trace
} from 'vscode-languageclient/node';

let client: LanguageClient | undefined;

export async function activate(context: vscode.ExtensionContext): Promise<void> {
  await startLanguageServer(context);

  context.subscriptions.push(vscode.workspace.onDidChangeConfiguration(async event => {
    if (event.affectsConfiguration('expanse.server.path') || event.affectsConfiguration('expanse.server.trace')) {
      await restartLanguageServer(context);
    }
  }));
}

export async function deactivate(): Promise<void> {
  await stopLanguageServer();
}

async function restartLanguageServer(context: vscode.ExtensionContext): Promise<void> {
  await stopLanguageServer();
  await startLanguageServer(context);
}

async function startLanguageServer(context: vscode.ExtensionContext): Promise<void> {
  const config = vscode.workspace.getConfiguration('expanse');
  const command = config.get<string>('server.path', 'expanse').trim() || 'expanse';
  const trace = config.get<string>('server.trace', 'off');

  const serverOptions: ServerOptions = {
    command,
    args: ['--lsp'],
    options: {
      cwd: vscode.workspace.workspaceFolders?.[0]?.uri.fsPath
    }
  };

  const outputChannel = vscode.window.createOutputChannel('Expanse Language Server');
  const clientOptions: LanguageClientOptions = {
    documentSelector: [{ scheme: 'file', language: 'expanse' }],
    outputChannel,
    traceOutputChannel: outputChannel,
    synchronize: {
      configurationSection: 'expanse'
    }
  };

  client = new LanguageClient(
    'expanseLanguageServer',
    'Expanse Language Server',
    serverOptions,
    clientOptions
  );
  client.setTrace(toTrace(trace));

  context.subscriptions.push(client, outputChannel);

  try {
    await client.start();
  } catch (error) {
    void vscode.window.showWarningMessage(`Failed to start Expanse language server: ${String(error)}`);
  }
}

async function stopLanguageServer(): Promise<void> {
  if (client === undefined) {
    return;
  }
  const currentClient = client;
  client = undefined;
  await currentClient.stop();
}

function toTrace(value: string | undefined): Trace {
  switch (value) {
    case 'messages':
      return Trace.Messages;
    case 'verbose':
      return Trace.Verbose;
    default:
      return Trace.Off;
  }
}
